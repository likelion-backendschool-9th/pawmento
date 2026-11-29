package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.member.application.exception.EmailVerificationConflictException;
import com.pawmento.member.application.exception.EmailVerificationRequiredException;
import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.in.ResetPasswordCommand;
import com.pawmento.member.application.port.in.ResetPasswordUseCase;
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.ChangePasswordPort;
import com.pawmento.member.application.port.out.HashPasswordPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SendPasswordChangeMailPort;
import com.pawmento.member.application.port.out.UseEmailVerificationTokenPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.VerificationPurpose;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class ResetPasswordService implements ResetPasswordUseCase {

    private final LoadMemberPort loadMemberPort;
    private final HashPasswordPort passwordHasher;
    private final UseEmailVerificationTokenPort useTokenPort;
    private final ChangePasswordPort changePasswordPort;
    private final SendPasswordChangeMailPort changedMailPort;
    private final BackgroundTaskPort backgroundTasks;
    private final VerificationCodes codes;
    private final TransactionTemplate transaction;
    private final Clock clock;

    // BCrypt를 트랜잭션 밖에서 하려고 메서드에는 트랜잭션을 걸지 않는다. 가입(SignUpMemberService)과 같다
    @Override
    @Transactional(propagation = Propagation.NEVER)
    public void reset(ResetPasswordCommand command) {
        String email = Member.normalizeEmail(command.email());
        // #280-S12 토큰이 없으면 해시나 DB 연결 전에 거절한다
        String token = command.verificationToken();
        if (token == null || token.isBlank()) {
            throw new EmailVerificationRequiredException();
        }
        String tokenHash = codes.hash(token);
        // BCrypt는 느려서 회원을 찾기 전에 늘 한다. 가입 여부에 따라 걸리는 시간이 달라지지 않게 한다
        String passwordHash = passwordHasher.hash(command.newPassword());

        Optional<Member> member = loadMemberPort.loadByEmail(email);
        // #280 Q4 보내기·확인과 같은 규칙. 회원이 없어도 같은 토큰 사용 문장을 한 번 한다(그 이메일에는 줄이 없어 0줄이다)
        VerificationPurpose purpose = member
                .map(m -> m.hasPassword() ? VerificationPurpose.PASSWORD_RESET : VerificationPurpose.SET_PASSWORD)
                .orElse(VerificationPurpose.PASSWORD_RESET);
        Instant now = Instant.now(clock);

        Boolean firstTime = transaction.execute(status -> {
            // #280-S12·S14 토큰이 맞지 않거나 이미 썼으면 0줄이다. 같은 토큰으로 동시에 와도 한쪽만 1줄이다
            if (!useTokenPort.use(email, purpose, tokenHash, now) || member.isEmpty()) {
                throw new EmailVerificationRequiredException();
            }
            if (!changePasswordPort.changePassword(member.get().getId(), passwordHash)) {
                throw new EmailVerificationRequiredException();
            }
            return !member.get().hasPassword();
        });

        // #280-S15 알림 메일은 뒤에서 보낸다. 실패해도 바꾼 비밀번호는 그대로다 (Q6)
        MailRequestOrigin origin = new MailRequestOrigin(now, command.userAgent());
        backgroundTasks.run(() -> notifyChanged(email, Boolean.TRUE.equals(firstTime), origin));
    }

    private void notifyChanged(String email, boolean firstTime, MailRequestOrigin origin) {
        try {
            changedMailPort.send(email, firstTime, origin);
        }
        catch (VerificationMailUnavailableException e) {
            log.warn("Password changed mail could not be sent", e);
        }
    }
}
