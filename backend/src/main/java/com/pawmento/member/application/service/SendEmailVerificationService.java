package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.DuplicateEmailException;
import com.pawmento.member.application.exception.EmailVerificationConflictException;
import com.pawmento.member.application.exception.EmailVerificationDailyLimitException;
import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.in.SendEmailVerificationCommand;
import com.pawmento.member.application.port.in.SendEmailVerificationResult;
import com.pawmento.member.application.port.in.SendEmailVerificationUseCase;
import com.pawmento.member.application.port.out.ReleaseEmailVerificationPort;
import com.pawmento.member.application.port.out.ExistsMemberPort;
import com.pawmento.member.application.port.out.LoadEmailVerificationPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.ResendEmailVerificationPort;
import com.pawmento.member.application.port.out.SaveEmailVerificationPort;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.VerificationPurpose;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class SendEmailVerificationService implements SendEmailVerificationUseCase {

    // 하루 상한(#280-R5)은 한국 시간 날짜로 센다. "내일 다시"가 사용자의 하루와 맞아야 한다
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ExistsMemberPort existsMemberPort;
    private final LoadEmailVerificationPort loadPort;
    private final SaveEmailVerificationPort savePort;
    private final ResendEmailVerificationPort resendPort;
    private final ReleaseEmailVerificationPort releasePort;
    private final SendVerificationMailPort mailPort;
    private final LoadMemberPort loadMemberPort;
    private final BackgroundTaskPort backgroundTasks;
    private final VerificationCodes codes;
    private final Clock clock;
    
    @Override
    public SendEmailVerificationResult send(SendEmailVerificationCommand command) {
        VerificationPurpose purpose = VerificationPurposes.open(command.purpose());
        String email = Member.normalizeEmail(command.email());
        Instant now = Instant.now(clock);
        MailRequestOrigin origin = new MailRequestOrigin(now, command.userAgent());

        if (purpose == VerificationPurpose.PASSWORD_RESET) {
        // #280 Q3 가입 여부·다시 받기 간격·하루 상한을 응답 내용과 걸리는 시간 어디에도 드러내지 않으려고,
        // 회원 찾기부터 메일까지 전부 뒤에서 하고 늘 같은 응답을 준다
        backgroundTasks.run(() -> sendPasswordReset(email, origin));
        return new SendEmailVerificationResult(email, now.plus(EmailVerification.CODE_VALID_FOR),
                now.plus(EmailVerification.RESEND_AFTER), EmailVerification.CODE_VALID_FOR.toSeconds(),
                EmailVerification.RESEND_AFTER.toSeconds());
        }

        // 가입용 인증번호를 받기 전에, 탈퇴 대기 이메일이면 복구로 안내한다 (#155-S13)
        if (existsMemberPort.existsByEmail(email)) {
            throw EmailConflicts.of(existsMemberPort, email);
        }

        LocalDate today = LocalDate.ofInstant(now, SEOUL);
        Optional<EmailVerification> previous = loadPort.load(email, purpose);

		String code;
		EmailVerification sent;
		if (previous.isEmpty()) {
			// 처음 보낸다. 동시에 처음 보내기가 두 번 오면 유일 제약으로 한쪽이 409다
			code = codes.newCode();
			sent = savePort.save(EmailVerification.send(email, purpose, codes.hash(code), now, today));
		}
		else {
			// #279-S3 60초 안이면 거절하고, 지났으면 직전 번호와 다른 번호로 바꾼다
			EmailVerification last = previous.get();
			if (!last.canResendAt(now)) {
				throw new EmailVerificationConflictException();
			}
            if (!last.canSendOn(today)) {
                throw new EmailVerificationDailyLimitException();
            }
			code = codes.newCodeOtherThan(last.getCodeHash());
			sent = last.resend(codes.hash(code), now, today);
			if (!resendPort.resend(sent, now.minus(EmailVerification.RESEND_AFTER))) {
				throw new EmailVerificationConflictException();
			}
		}

		try {
			mailPort.send(email, purpose, code, sent.getCodeExpiresAt(),
                    new MailRequestOrigin(now, command.userAgent()));
		}
		catch (VerificationMailUnavailableException e) {
                // #279-S4 보내지 못한 번호는 쓸 수 없게 하고 바로 다시 요청할 수 있게 한다. 줄은 남겨 그날 보낸 횟수를 유지한다 (고침 #280)
                releasePort.release(sent.getId(), sent.getSendId(), Instant.now(clock));
                throw e;
            }
        // 메일 서버를 기다린 시간을 빼려고 응답 직전에 시계를 다시 읽는다
        Instant answered = Instant.now(clock);
        return new SendEmailVerificationResult(email, sent.getCodeExpiresAt(), sent.resendableAt(),
                secondsLeft(answered, sent.getCodeExpiresAt()),
                secondsToWait(answered, sent.resendableAt()));
    }

    // #280-R6 뒤에서 실행된다. 어느 경우에도 예외를 밖으로 던지지 않는다. 응답은 이미 나갔다
    private void sendPasswordReset(String email, MailRequestOrigin origin) {
        // 줄에서 기다린 시간이 번호 만료·다시 받기·하루 상한에 들어가도록 실행하는 시각을 다시 읽는다.
        // 메일에 적는 요청 시각은 origin에 그대로 둔다 (고침 #280: 리뷰 — 오래 기다리면 만료된 번호를 보낼 수 있음)
        Instant now = Instant.now(clock);
        Optional<Member> member = loadMemberPort.loadByEmail(email);
        if (member.isEmpty()) {
            return;   // #280-S5 가입되지 않은 이메일: 아무것도 하지 않는다
        }
        // #280 Q4 비밀번호가 있으면 재설정, 소셜로만 가입해 없으면 처음 설정이다
        VerificationPurpose purpose = member.get().hasPassword()
                ? VerificationPurpose.PASSWORD_RESET : VerificationPurpose.SET_PASSWORD;
        LocalDate today = LocalDate.ofInstant(now, SEOUL);
        Optional<EmailVerification> previous = loadPort.load(email, purpose);

        String code;
        EmailVerification sent;
        if (previous.isEmpty()) {
            code = codes.newCode();
            try {
                sent = savePort.save(EmailVerification.send(email, purpose, codes.hash(code), now, today));
            }
            catch (EmailVerificationConflictException e) {
                return;   // 동시에 온 처음 보내기 중 다른 쪽이 보냈다
            }
        }
        else {
            EmailVerification last = previous.get();
            // #280-S6 60초 안이거나 오늘 5번 보냈으면 조용히 보내지 않는다
            if (!last.canResendAt(now) || !last.canSendOn(today)) {
                return;
            }
            code = codes.newCodeOtherThan(last.getCodeHash());
            sent = last.resend(codes.hash(code), now, today);
            if (!resendPort.resend(sent, now.minus(EmailVerification.RESEND_AFTER))) {
                return;   // 저장하는 순간 다른 다시 받기가 먼저 했거나 상한에 걸렸다
            }
        }

        try {
            mailPort.send(email, purpose, code, sent.getCodeExpiresAt(), origin);
        }
        catch (VerificationMailUnavailableException e) {
            // #280-S8 보내지 못한 번호는 쓸 수 없게 하고 바로 다시 받을 수 있게 한다. 그날 보낸 횟수는 남긴다
            releasePort.release(sent.getId(), sent.getSendId(), Instant.now(clock));
            log.warn("Password reset mail could not be sent", e);
        }
    }

    // 만료까지 남은 초는 버린다. 화면이 조금 일찍 만료를 보여 주는 쪽이 안전하다
    private static long secondsLeft(Instant from, Instant until) {
        return Math.max(0, Duration.between(from, until).toSeconds());
    }

    // 다시 받기까지 기다릴 초는 올린다. 버튼이 서버보다 일찍 열리면 409를 받는다
    private static long secondsToWait(Instant from, Instant until) {
        return Math.max(0, Math.ceilDiv(Duration.between(from, until).toMillis(), 1000));
    }
}
