package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.member.application.exception.EmailVerificationRequiredException;
import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.in.ResetPasswordCommand;
import com.pawmento.member.application.port.in.ResetPasswordUseCase;
import com.pawmento.member.application.port.out.ChangePasswordPort;
import com.pawmento.member.application.port.out.HashPasswordPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SendPasswordChangeMailPort;
import com.pawmento.member.application.port.out.SpendEmailVerificationTokenPort;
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
    private final SpendEmailVerificationTokenPort spendTokenPort;
    private final ChangePasswordPort changePasswordPort;
    private final SendPasswordChangeMailPort changedMailPort;
    private final VerificationCodes codes;
    private final TransactionTemplate transaction;
    private final Clock clock;

    // BCrypt를 트랜잭션 밖에서 하려고 메서드에는 트랜잭션을 걸지 않는다. 가입(SignUpMemberService)과 같다.
    // 토큰이 비어 있는 요청은 ResetPasswordRequest의 @NotBlank가 먼저 400으로 막는다 (#280-S12)
    @Override
    @Transactional(propagation = Propagation.NEVER)
    public void reset(ResetPasswordCommand command) {
        String email = Member.normalizeEmail(command.email());
        String tokenHash = codes.hash(command.verificationToken());
        // BCrypt는 느려서 회원을 찾기 전에 늘 한다. 가입 여부에 따라 걸리는 시간이 달라지지 않게 한다
        String passwordHash = passwordHasher.hash(command.newPassword());

        Optional<Member> member = loadMemberPort.loadByEmail(email);
        // #891 비밀번호 찾기는 비밀번호가 있는 회원의 재설정만 한다. 회원이 없거나 소셜로만 가입했어도
        // 같은 토큰 사용 문장을 한 번 한다(그 이메일에는 PASSWORD_RESET 줄이 없어 0줄이다) (고침 #280 Q4)
        VerificationPurpose purpose = VerificationPurpose.PASSWORD_RESET;
        Instant now = Instant.now(clock);

        Boolean firstTime = transaction.execute(status -> {
            // #280-S12·S14 토큰이 맞지 않거나 이미 썼으면 0줄이다. 같은 토큰으로 동시에 와도 한쪽만 1줄이다
            // #891 비밀번호가 없는 회원(소셜 전용)은 처음 설정 토큰이 남아 있어도 거절한다
            if (!spendTokenPort.spend(email, purpose, tokenHash, now) || member.isEmpty()
                    || !member.get().hasPassword()) {
                throw new EmailVerificationRequiredException();
            }
            if (!changePasswordPort.changePassword(member.get().getId(), passwordHash)) {
                throw new EmailVerificationRequiredException();
            }
            return !member.get().hasPassword();
        });

        // #280-S15 알림 메일은 커밋한 뒤 응답 전에 보낸다. 뒤에서 하는 일에 맡기면 대기열이 찼을 때 버려진다.
        // 여기까지 온 요청은 메일함 주인이라 걸리는 시간으로 드러날 것이 없다. 실패해도 바꾼 비밀번호는 그대로다 (Q6, 고침 #280: 리뷰)
        notifyChanged(email, Boolean.TRUE.equals(firstTime), new MailRequestOrigin(now, command.userAgent()));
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
