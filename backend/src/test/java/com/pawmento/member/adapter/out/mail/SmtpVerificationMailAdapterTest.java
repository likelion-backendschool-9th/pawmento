package com.pawmento.member.adapter.out.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.domain.VerificationPurpose;

class SmtpVerificationMailAdapterTest {

	// 한국 시각 18:10
	private static final Instant EXPIRES_AT = Instant.parse("2026-11-26T09:10:00Z");

	// 한국 시각 2026-11-26 18:05, iPhone의 Safari
	private static final MailRequestOrigin ORIGIN = new MailRequestOrigin(Instant.parse("2026-11-26T09:05:00Z"),
			"Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1");

	private final JavaMailSender mailSender = mock(JavaMailSender.class);

	private final SmtpVerificationMailAdapter adapter = new SmtpVerificationMailAdapter(mailSender, "team@pawmento.dev");

	@Test
	@DisplayName("#279-S1 [외부] 용도마다 제목을 다르게 보내고, 가입 메일 본문에 번호와 한국 시각 마감을 담는다")
	void sendsCodeMail() {
		adapter.send("a@test.com", VerificationPurpose.SIGNUP, "048213", EXPIRES_AT, ORIGIN);

		ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender).send(sent.capture());
		SimpleMailMessage message = sent.getValue();
		assertThat(message.getFrom()).isEqualTo("team@pawmento.dev");
		assertThat(message.getTo()).containsExactly("a@test.com");
		assertThat(message.getSubject()).as("용도=%s", VerificationPurpose.SIGNUP).isEqualTo("[PawMento] 회원가입 인증번호");
		assertThat(message.getText()).contains("인증번호: 048213").contains("18:10까지");

		clearInvocations(mailSender);
		adapter.send("a@test.com", VerificationPurpose.PASSWORD_RESET, "111111", EXPIRES_AT, ORIGIN);
		adapter.send("a@test.com", VerificationPurpose.SET_PASSWORD, "222222", EXPIRES_AT, ORIGIN);

		ArgumentCaptor<SimpleMailMessage> resetAndSetup = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender, times(2)).send(resetAndSetup.capture());
		assertThat(resetAndSetup.getAllValues()).extracting(SimpleMailMessage::getSubject)
				.as("용도 순서=%s, %s", VerificationPurpose.PASSWORD_RESET, VerificationPurpose.SET_PASSWORD)
				.containsExactly("[PawMento] 비밀번호 재설정 인증번호", "[PawMento] 비밀번호 설정 인증번호");
	}

	@Test
	@DisplayName("#279-S4 메일 서버 연결·발송·인증에 실패하면 503용 예외로 바꾸고 원인을 남긴다")
	void mailFailureBecomesUnavailable() {
		// JavaMailSenderImpl은 연결이나 발송에 실패하면 실패한 메일을 failedMessages에 담는다
		IllegalStateException refused = new IllegalStateException("connection refused");
		MailSendException connection = new MailSendException("Mail server connection failed", refused,
				Map.of(new Object(), refused));
		doThrow(connection).when(mailSender).send(any(SimpleMailMessage.class));

		assertThatThrownBy(() -> adapter.send("a@test.com", VerificationPurpose.SIGNUP, "123456", EXPIRES_AT, ORIGIN))
				.isInstanceOf(VerificationMailUnavailableException.class)
				.hasCause(connection);

		doThrow(new MailAuthenticationException("bad password")).when(mailSender).send(any(SimpleMailMessage.class));
		assertThatThrownBy(() -> adapter.send("a@test.com", VerificationPurpose.SIGNUP, "123456", EXPIRES_AT, ORIGIN))
				.isInstanceOf(VerificationMailUnavailableException.class);
	}

	@Test
	@DisplayName("#279-S4 [외부] 서버가 메일을 받은 뒤 연결 닫기만 실패하면 보낸 것으로 본다 (사용자는 번호를 받는다)")
	void closeFailureAfterAcceptedIsSuccess() {
		// JavaMailSenderImpl은 모든 메일을 보낸 뒤 transport.close()만 실패하면 failedMessages 없이 던진다
		MailSendException closeFailed = new MailSendException("Failed to close server connection after message sending",
				new IllegalStateException("socket closed"));
		doThrow(closeFailed).when(mailSender).send(any(SimpleMailMessage.class));

		assertThatCode(() -> adapter.send("a@test.com", VerificationPurpose.SIGNUP, "123456", EXPIRES_AT, ORIGIN))
				.doesNotThrowAnyException();
	}


	@Test
	@DisplayName("#280 Q7 본문에 요청한 기기와 한국 시각이 있고, 텍스트 블록 들여쓰기가 메일에 남지 않는다")
	void bodyShowsOriginWithoutIndent() {
		adapter.send("a@test.com", VerificationPurpose.PASSWORD_RESET, "482913", EXPIRES_AT, ORIGIN);

		ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender).send(sent.capture());
		String text = sent.getValue().getText();
		assertThat(text).isEqualTo("""
				PawMento 비밀번호 재설정 인증번호입니다.

				인증번호: 482913

				18:10까지 입력해 주세요.

				요청한 기기: iPhone의 Safari
				요청한 시각: 2026-11-26 18:05

				본인이 요청하지 않았다면 이 메일은 무시해도 됩니다.
				""");
		assertThat(text).doesNotContain("Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1");
	}

	@Test
	@DisplayName("#280-S15 변경 알림은 \"변경\"·\"설정\" 제목과 바꾼 기기·한국 시각이 담긴 본문이고, 링크는 넣지 않는다 (Q6·Q7)")
	void sendsPasswordChangedMail() {
		adapter.send("a@test.com", false, ORIGIN);
		adapter.send("b@test.com", true, ORIGIN);

		ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender, times(2)).send(sent.capture());
		SimpleMailMessage changed = sent.getAllValues().get(0);
		assertThat(changed.getFrom()).isEqualTo("team@pawmento.dev");
		assertThat(changed.getTo()).containsExactly("a@test.com");
		assertThat(changed.getSubject()).isEqualTo("[PawMento] 비밀번호가 변경되었어요");
		assertThat(changed.getText()).isEqualTo("""
				PawMento 계정의 비밀번호가 변경되었어요.

				바꾼 기기: iPhone의 Safari
				바꾼 시각: 2026-11-26 18:05

				본인이 한 것이 맞다면 이 메일은 무시해도 됩니다.
				본인이 아니라면 바로 로그인 화면의 [비밀번호 찾기]로 비밀번호를 다시 바꿔 주세요.
				""");
		assertThat(changed.getText()).doesNotContain("http");

		SimpleMailMessage firstTime = sent.getAllValues().get(1);
		assertThat(firstTime.getSubject()).isEqualTo("[PawMento] 비밀번호가 설정되었어요");
		assertThat(firstTime.getText()).startsWith("PawMento 계정의 비밀번호가 설정되었어요.");
	}

}
