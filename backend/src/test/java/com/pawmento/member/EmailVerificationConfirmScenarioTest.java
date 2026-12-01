package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.lessThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.TestcontainersConfiguration;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.application.service.VerificationCodes;
import com.pawmento.member.domain.VerificationPurpose;

// 시나리오는 docs/member/email-verification.md #279-S5~S7. 보낸 번호는 가짜 메일 포트에서 읽는다.
// 서비스는 트랜잭션 없이 문장마다 저장하므로 테스트에도 트랜잭션을 두지 않고, 끝나면 테스트 이메일을 지운다
@Import({ TestcontainersConfiguration.class, EmailVerificationConfirmScenarioTest.FakeMailConfig.class })
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class EmailVerificationConfirmScenarioTest {

	private static final String INVALID = "인증번호가 맞지 않거나 만료됐어요.";

	private final String email = "confirm-" + UUID.randomUUID() + "@test.com";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private FakeMailbox mailbox;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private VerificationCodes verificationCodes;

	@TestConfiguration
	static class FakeMailConfig {

		@Bean
		@Primary
		FakeMailbox fakeMailbox() {
			return new FakeMailbox();
		}

	}

	// 보낸 번호를 이메일별로 기억한다
	static class FakeMailbox implements SendVerificationMailPort {

		private final List<String[]> sent = new CopyOnWriteArrayList<>();

		@Override
		public void send(String email, VerificationPurpose purpose, String code, Instant expiresAt,
				MailRequestOrigin origin) {
			sent.add(new String[] { email, code });
		}

		String lastCodeTo(String email) {
			return sent.stream().filter(mail -> mail[0].equals(email)).reduce((first, second) -> second)
					.map(mail -> mail[1]).orElseThrow();
		}

	}

	@AfterEach
	void cleanUp() {
		jdbcTemplate.update("delete from email_verification where email = ?", email);
	}

	private String sendCode() throws Exception {
		mockMvc.perform(post("/api/v1/auth/email-verifications").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"" + email + "\",\"purpose\":\"SIGNUP\"}"))
			.andExpect(status().isAccepted());
		return mailbox.lastCodeTo(email);
	}

	private ResultActions confirm(String email, String code) throws Exception {
		return confirm(email, "SIGNUP", code);
	}

	private ResultActions confirm(String email, String purpose, String code) throws Exception {
		String jsonPurpose = purpose == null ? "null" : "\"" + purpose + "\"";
		String body = "{\"email\":\"" + email + "\",\"purpose\":" + jsonPurpose + ",\"code\":\"" + code + "\"}";
		return mockMvc.perform(post("/api/v1/auth/email-verifications/confirm").contentType(MediaType.APPLICATION_JSON)
				.content(body));
	}

	private static String wrong(String code) {
		return code.equals("000000") ? "000001" : "000000";
	}

	private Integer failedAttempts() {
		return jdbcTemplate.queryForObject("select failed_attempts from email_verification where email = ?",
				Integer.class, email);
	}

	@Test
	@DisplayName("#279-S5 로그인 없이 맞는 번호를 넣으면 200과 가입 토큰을 받고, DB에는 토큰의 해시와 확인 시각만 남는다")
	void rightCodeReturnsToken() throws Exception {
		String code = sendCode();

		String body = confirm(email.toUpperCase(), code)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.verificationToken").isString())
			.andExpect(jsonPath("$.expiresAt").exists())
			.andExpect(jsonPath("$.expiresInSeconds").value(allOf(greaterThanOrEqualTo(1790), lessThanOrEqualTo(1800))))
			.andReturn().getResponse().getContentAsString();

		String token = JsonPath.read(body, "$.verificationToken");
		assertThat(token).hasSize(43);
		String tokenHash = jdbcTemplate.queryForObject("select token_hash from email_verification where email = ?",
				String.class, email);
		assertThat(tokenHash).hasSize(64).isNotEqualTo(token).isEqualTo(verificationCodes.hash(token));
		assertThat(jdbcTemplate.queryForObject("select verified_at is not null from email_verification where email = ?",
				Boolean.class, email)).isTrue();
	}

	@Test
	@DisplayName("#279-S5 틀린 번호·보낸 적 없는 이메일·만료 번호·형식 오류는 400이고 틀린 번호만 한 번 센다")
	void invalidCodesAndRequestsAreRejected() throws Exception {
		String code = sendCode();

		assertThatCode(() -> confirm(email, wrong(code))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value(INVALID)))
			.as("틀린 번호=%s", wrong(code)).doesNotThrowAnyException();
		assertThat(failedAttempts()).as("틀린 번호=%s", wrong(code)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("select verified_at is null from email_verification where email = ?",
				Boolean.class, email)).as("틀린 번호=%s", wrong(code)).isTrue();

		String unknownEmail = "nobody-" + UUID.randomUUID() + "@test.com";
		assertThatCode(() -> confirm(unknownEmail, code)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value(INVALID)))
			.as("보낸 적 없는 이메일=%s", unknownEmail).doesNotThrowAnyException();

		cleanUp();

		String expiredCode = sendCode();
		jdbcTemplate.update("update email_verification set code_expires_at = now() - interval '1 second' where email = ?",
				email);

		assertThatCode(() -> confirm(email, expiredCode)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value(INVALID)))
			.as("만료된 번호=%s", expiredCode).doesNotThrowAnyException();
		assertThat(failedAttempts()).as("만료된 번호=%s", expiredCode).isZero();

		cleanUp();

		String validCode = sendCode();
		assertThatCode(() -> confirm(email, "")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION")))
			.as("번호=%s", "빈 문자열").doesNotThrowAnyException();
		assertThatCode(() -> confirm("not-an-email", "123456")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION")))
			.as("이메일=%s", "not-an-email").doesNotThrowAnyException();

		assertThat(failedAttempts()).as("입력=%s", "빈 번호와 잘못된 이메일").isZero();

		confirm(email, "SET_PASSWORD", validCode)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("지원하지 않는 인증 용도입니다."));
		assertThat(failedAttempts()).as("확인 용도=%s", "SET_PASSWORD").isZero();

		for (String purpose : new String[] { "signup", "", null }) {
			assertThatCode(() -> confirm(email, purpose, validCode)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION")))
				.as("확인 용도=%s", purpose).doesNotThrowAnyException();
			assertThat(failedAttempts()).as("확인 용도=%s", purpose).isZero();
		}
	}

	@Test
	@DisplayName("#279-S6 다섯 번 틀린 뒤에는 맞는 번호도 400이고, 새로 받으면 다시 확인할 수 있다")
	void fiveFailuresBlockUntilResend() throws Exception {
		String code = sendCode();
		for (int i = 1; i <= 5; i++) {
			assertThatCode(() -> confirm(email, wrong(code)).andExpect(status().isBadRequest()))
				.as("틀린 번호의 입력 순서=%s", i).doesNotThrowAnyException();
		}
		assertThat(failedAttempts()).isEqualTo(5);

		confirm(email, code)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(INVALID));
		assertThat(failedAttempts()).as("다섯 번 실패 후 입력=%s", "맞는 번호").isEqualTo(5);

		jdbcTemplate.update("update email_verification set sent_at = sent_at - interval '61 seconds' where email = ?",
				email);
		String newCode = sendCode();
		assertThat(failedAttempts()).isZero();
		confirm(email, newCode).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#279-S7 한 번 확인한 번호로 다시 확인하면 400이다")
	void confirmOnlyOnce() throws Exception {
		String code = sendCode();
		confirm(email, code).andExpect(status().isOk());

		confirm(email, code)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(INVALID));
	}

	@Test
	@DisplayName("#279-S3 다시 받으면 이전 번호는 5분이 남았어도 400이고, 새 번호만 확인된다")
	void resendInvalidatesPreviousCode() throws Exception {
		String first = sendCode();
		jdbcTemplate.update("update email_verification set sent_at = sent_at - interval '61 seconds' where email = ?",
				email);
		String second = sendCode();

		confirm(email, first)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value(INVALID));
		confirm(email, second).andExpect(status().isOk());
	}
}
