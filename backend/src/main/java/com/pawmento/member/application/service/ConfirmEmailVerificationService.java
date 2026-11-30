package com.pawmento.member.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.InvalidVerificationCodeException;
import com.pawmento.member.application.port.in.ConfirmEmailVerificationCommand;
import com.pawmento.member.application.port.in.ConfirmEmailVerificationResult;
import com.pawmento.member.application.port.in.ConfirmEmailVerificationUseCase;
import com.pawmento.member.application.port.out.ConfirmEmailVerificationPort;
import com.pawmento.member.application.port.out.LoadEmailVerificationPort;
import com.pawmento.member.application.port.out.RecordEmailVerificationFailurePort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.VerificationPurpose;

import jakarta.validation.constraints.Email;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ConfirmEmailVerificationService implements ConfirmEmailVerificationUseCase {

    // 비교할 줄이 없을 때 실패 기록에 넘기는 값. 이런 줄은 없어서 아무것도 바뀌지 않는다
    private static final Long NO_ROW_ID = 0L;
    private static final String NO_ROW_SEND_ID = "";

    private final LoadEmailVerificationPort loadPort;
    private final RecordEmailVerificationFailurePort failurePort;
    private final ConfirmEmailVerificationPort confirmPort;
    private final LoadMemberPort loadMemberPort;
    private final VerificationCodes codes;
    private final Clock clock;

    @Override
    public ConfirmEmailVerificationResult confirm(ConfirmEmailVerificationCommand command) {
        VerificationPurpose requested = VerificationPurposes.open(command.purpose());
        String email = Member.normalizeEmail(command.email());
        Instant now = Instant.now(clock);
        // #280-R7 회원이 없어도 PASSWORD_RESET으로 같은 줄 찾기를 한다. 그 이메일에는 줄이 없어 아래에서 같은 400이 된다
        VerificationPurpose purpose = storedPurpose(requested, email).orElse(VerificationPurpose.PASSWORD_RESET);
        EmailVerification verification = loadPort.load(email, purpose)
                .filter(current -> current.isConfirmableAt(now))
                .orElse(null);

        // 비교할 줄이 없다(없음·만료·5회·이미 확인)
        if (verification == null) {
            // #280 비밀번호 찾기만, 가입 여부와 상관없이 실패까지 DB에 가는 횟수를 같게 하려고 없는 id로 같은 쓰기를 한 번 한다.
            // 가입 인증은 가입 여부를 숨기지 않아 바로 400이다 (고침 #280: 리뷰)
            if (requested == VerificationPurpose.PASSWORD_RESET) {
                failurePort.recordFailure(NO_ROW_ID, NO_ROW_SEND_ID);
            }
            throw new InvalidVerificationCodeException();
        }
        if (command.code() == null || !matches(codes.hash(command.code()), verification.getCodeHash())) {
            // #279-S6 틀린 번호는 한 번 센다. 다섯 번에서 멈추는 것은 저장 쿼리가 지킨다
            failurePort.recordFailure(verification.getId(), verification.getSendId());
            throw new InvalidVerificationCodeException();
        }

        String token = codes.newToken();
        EmailVerification confirmed = verification.confirm(codes.hash(token), now);
        // 읽은 뒤 다시 받기·다섯 번째 실패·다른 확인이 있었으면 저장되지 않는다
        if (!confirmPort.confirm(confirmed)) {
            throw new InvalidVerificationCodeException();
        }
        // 조회·잠금 대기에 걸린 시간을 빼려고 저장이 끝난 뒤 시계를 다시 읽는다
        Instant answered = Instant.now(clock);
        return new ConfirmEmailVerificationResult(token, confirmed.getTokenExpiresAt(),
                Math.max(0, Duration.between(answered, confirmed.getTokenExpiresAt()).toSeconds()));
    }

    // #280 Q4 보내기와 같은 규칙이다. 비밀번호가 있으면 PASSWORD_RESET, 소셜로만 가입해 없으면 SET_PASSWORD
    private Optional<VerificationPurpose> storedPurpose(VerificationPurpose requested, String email) {
        if (requested != VerificationPurpose.PASSWORD_RESET) {
            return Optional.of(requested);
        }
        return loadMemberPort.loadByEmail(email)
                .map(member -> member.hasPassword() ? VerificationPurpose.PASSWORD_RESET : VerificationPurpose.SET_PASSWORD);
    }

    private static boolean matches(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
