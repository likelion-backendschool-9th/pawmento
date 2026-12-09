package com.pawmento.member.adapter.out.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SendPasswordChangeMailPort;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.domain.VerificationPurpose;

// 인증번호 메일과 비밀번호 변경 알림 메일을 글 메일로 보낸다. 번호는 메일 본문에만 있고 로그에는 남기지 않는다
@Component
class SmtpVerificationMailAdapter implements SendVerificationMailPort, SendPasswordChangeMailPort {

	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm")
			.withZone(ZoneId.of("Asia/Seoul"));
	private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
			.withZone(ZoneId.of("Asia/Seoul"));

	private final JavaMailSender mailSender;

	private final String from;

	SmtpVerificationMailAdapter(JavaMailSender mailSender, @Value("${pawmento.mail.from}") String from) {
		this.mailSender = mailSender;
		this.from = from;
	}

	@Override
	public void send(String email, VerificationPurpose purpose, String code, Instant expiresAt,
			MailRequestOrigin origin) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(MailRecipients.toAscii(email));
		message.setSubject("[PawMento] " + title(purpose) + " 인증번호");
		message.setText("""
				PawMento %s 인증번호입니다.

				인증번호: %s

				%s까지 입력해 주세요.

				요청한 기기: %s
				요청한 시각: %s

				본인이 요청하지 않았다면 이 메일은 무시해도 됩니다.
				""".formatted(title(purpose), code, TIME.format(expiresAt),
				DeviceNames.describe(origin.userAgent()), DATE_TIME.format(origin.requestedAt())));
		deliver(message);
	}

	// #280-S15 비밀번호를 바꾸거나 처음 정했다고 알린다. 피싱 메일과 헷갈리지 않게 링크는 넣지 않는다 (Q6)
	@Override
	public void send(String email, boolean firstTime, MailRequestOrigin origin) {
		String done = firstTime ? "설정" : "변경";
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(MailRecipients.toAscii(email));
		message.setSubject("[PawMento] 비밀번호가 " + done + "되었어요");
		message.setText("""
				PawMento 계정의 비밀번호가 %s되었어요.

				바꾼 기기: %s
				바꾼 시각: %s

				본인이 한 것이 맞다면 이 메일은 무시해도 됩니다.
				본인이 아니라면 바로 로그인 화면의 [비밀번호 찾기]로 비밀번호를 다시 바꿔 주세요.
				""".formatted(done, DeviceNames.describe(origin.userAgent()), DATE_TIME.format(origin.requestedAt())));
		deliver(message);
	}

	// 메일 서버가 받은 뒤 연결 닫기만 실패하면(실패 메일 목록이 비어 있음) 보낸 것으로 본다 (#279-S4)
	private void deliver(SimpleMailMessage message) {
		try {
			mailSender.send(message);
		}
		catch (MailSendException e) {
			if (e.getFailedMessages().isEmpty()) {
				return;
			}
			throw new VerificationMailUnavailableException(e);
		}
		catch (MailException e) {
			throw new VerificationMailUnavailableException(e);
		}
	}

	private static String title(VerificationPurpose purpose) {
		return switch (purpose) {
			case SIGNUP -> "회원가입";
			case PASSWORD_RESET -> "비밀번호 재설정";
		};
	}

}
