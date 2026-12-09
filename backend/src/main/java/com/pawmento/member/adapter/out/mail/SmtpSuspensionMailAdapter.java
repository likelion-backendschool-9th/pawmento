package com.pawmento.member.adapter.out.mail;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import jakarta.mail.SendFailedException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.SendSuspensionMailPort;

// 정지 안내 메일 (#1017-R7, 이용약관 제12조 ②). 사유, 끝나는 시각(한국 시간), 막히는 기능과 계속 되는 기능,
// 이의 신청 경로를 알린다. 피싱 메일과 헷갈리지 않게 링크는 넣지 않는다(비밀번호 변경 알림과 같음)
@Component
class SmtpSuspensionMailAdapter implements SendSuspensionMailPort {

	private static final Logger log = LoggerFactory.getLogger(SmtpSuspensionMailAdapter.class);

	private static final DateTimeFormatter END = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")
		.withZone(ZoneId.of("Asia/Seoul"));

	private final JavaMailSender mailSender;

	private final String from;

	private final String contactEmail;

	SmtpSuspensionMailAdapter(JavaMailSender mailSender, @Value("${pawmento.mail.from}") String from,
			@Value("${pawmento.legal.contact-email}") String contactEmail) {
		this.mailSender = mailSender;
		this.from = from;
		this.contactEmail = contactEmail;
	}

	@Override
	public Outcome send(String email, Instant endsAt, String reason) {
		SimpleMailMessage message = new SimpleMailMessage();
		message.setFrom(from);
		message.setTo(email);
		message.setSubject("[PawMento] 계정 이용이 일부 제한되었어요");
		message.setText("""
				PawMento 이용약관 제12조에 따라 계정 이용을 일부 제한했어요.

				제한 사유: %s
				제한이 끝나는 시각: %s (한국 시간)

				제한되는 기능: 커뮤니티 글·댓글 쓰기와 고치기, 좋아요, 신고
				그대로 쓸 수 있는 기능: 로그인, 커뮤니티 읽기, 일기·산책·반려동물 등 내 기록, 문의하기

				이의가 있으면 앱의 [문의하기]나 문의 이메일(%s)로 알려 주세요.
				제한이 끝나는 시각이 지나면 따로 신청하지 않아도 다시 이용할 수 있어요.
				""".formatted(reason, END.format(endsAt), contactEmail));
		try {
			mailSender.send(message);
			return Outcome.SENT;
		}
		catch (MailAuthenticationException | MailPreparationException | MailParseException e) {
			// 로그인하지 못했거나 메일을 만들지 못해 메일 서버에 넘기지 않았다
			log.warn("정지 안내 메일을 보내지 못했습니다: {}", e.getClass().getSimpleName());
			return Outcome.REJECTED;
		}
		catch (MailSendException e) {
			// 메일 서버가 받은 뒤 연결 닫기만 실패하면(실패 메일 목록이 비어 있음) 보낸 것으로 본다 (#279-S4와 같음)
			if (e.getFailedMessages().isEmpty()) {
				return Outcome.SENT;
			}
			Outcome outcome = e.getFailedMessages().values().stream().allMatch(SmtpSuspensionMailAdapter::notAccepted)
					? Outcome.REJECTED : Outcome.UNKNOWN;
			log.warn("정지 안내 메일을 보내지 못했습니다: {} ({})", e.getClass().getSimpleName(), outcome);
			return outcome;
		}
		catch (MailException e) {
			log.warn("정지 안내 메일 결과를 알 수 없습니다: {}", e.getClass().getSimpleName());
			return Outcome.UNKNOWN;
		}
	}

	// 메일 서버가 받지 않은 것이 확실한 오류만 고른다 (PR #1040 리뷰).
	// 서버가 거절 응답을 보냈으면(SendFailedException, SMTP 거절 응답 포함) 받지 않았다. 연결하지 못했으면(원인이 연결 단계에서만
	// 나는 예외) 서버에 닿지 않았다. 응답을 읽다 끊긴 경우처럼 나머지는 서버가 받았을 수 있다 (RFC 5321 §4.5.3.2.6)
	private static boolean notAccepted(Exception e) {
		if (e instanceof SendFailedException) {
			return true;
		}
		for (Throwable cause = e; cause != null; cause = cause.getCause()) {
			if (cause instanceof ConnectException || cause instanceof NoRouteToHostException
					|| cause instanceof UnknownHostException) {
				return true;
			}
		}
		return false;
	}
}
