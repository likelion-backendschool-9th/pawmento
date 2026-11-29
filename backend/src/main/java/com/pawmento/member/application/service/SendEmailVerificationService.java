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
import com.pawmento.member.application.port.out.ResendEmailVerificationPort;
import com.pawmento.member.application.port.out.SaveEmailVerificationPort;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.VerificationPurpose;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SendEmailVerificationService implements SendEmailVerificationUseCase {

    // 하루 상한(#280-R5)은 한국 시간 날짜로 센다. "내일 다시"가 사용자의 하루와 맞아야 한다
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ExistsMemberPort existsMemberPort;
    private final LoadEmailVerificationPort loadPort;
    private final SaveEmailVerificationPort savePort;
    private final ResendEmailVerificationPort resendPort;
    private final ReleaseEmailVerificationPort releasePort;
    private final SendVerificationMailPort mailPort;
    private final VerificationCodes codes;
    private final Clock clock;
    
    @Override
    public SendEmailVerificationResult send(SendEmailVerificationCommand command) {
        VerificationPurpose purpose = VerificationPurposes.open(command.purpose());
        String email = Member.normalizeEmail(command.email());
        if (existsMemberPort.existsByEmail(email)) {
            throw new DuplicateEmailException();
        }

        Instant now = Instant.now(clock);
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
			mailPort.send(email, purpose, code, sent.getCodeExpiresAt());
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

    // 만료까지 남은 초는 버린다. 화면이 조금 일찍 만료를 보여 주는 쪽이 안전하다
    private static long secondsLeft(Instant from, Instant until) {
        return Math.max(0, Duration.between(from, until).toSeconds());
    }

    // 다시 받기까지 기다릴 초는 올린다. 버튼이 서버보다 일찍 열리면 409를 받는다
    private static long secondsToWait(Instant from, Instant until) {
        return Math.max(0, Math.ceilDiv(Duration.between(from, until).toMillis(), 1000));
    }
}
