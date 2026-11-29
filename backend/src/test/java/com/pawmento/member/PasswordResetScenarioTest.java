package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.SendPasswordChangeMailPort;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.VerificationPurpose;
import com.pawmento.support.SignUpTokens;

// #280-R8 비밀번호 찾기 전체 흐름: 보내기 → 메일의 번호로 확인 → 토큰으로 바꾸기 → 새 비밀번호로 로그인
@Import({ TestcontainersConfiguration.class, PasswordResetScenarioTest.FakeMailConfig.class })
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class PasswordResetScenarioTest {

	private static final String OLD = "password123";
	private static final String NEW = "newpass456";

	private final List<String> emails = new CopyOnWriteArrayList<>();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SaveMemberPort saveMemberPort;

	@Autowired
	private FakeMailbox mailbox;

	@TestConfiguration
	static class FakeMailConfig {

		@Bean
		@Primary
		FakeMailbox fakeMailbox() {
			return new FakeMailbox();
		}

		// 맡긴 일을 그 자리에서 실행해, 응답이 오면 메일까지 끝나 있게 한다
		@Bean
		@Primary
		BackgroundTaskPort immediateBackgroundTasks() {
			return Runnable::run;
		}

	}

	record CodeMail(String email, VerificationPurpose purpose, String code) {
	}

	record ChangedMail(String email, boolean firstTime, MailRequestOrigin origin) {
	}

	static class FakeMailbox implements SendVerificationMailPort, SendPasswordChangeMailPort {

		final List<CodeMail> codes = new CopyOnWriteArrayList<>();

		final List<ChangedMail> changed = new CopyOnWriteArrayList<>();

		@Override
		public void send(String email, VerificationPurpose purpose, String code, Instant expiresAt,
				MailRequestOrigin origin) {
			codes.add(new CodeMail(email, purpose, code));
		}

		@Override
		public void send(String email, boolean firstTime, MailRequestOrigin origin) {
			changed.add(new ChangedMail(email, firstTime, origin));
		}

		String lastCodeTo(String email) {
			return codes.stream().filter(mail -> mail.email().equals(email)).reduce((a, b) -> b).orElseThrow().code();
		}

		List<ChangedMail> changedTo(String email) {
			return changed.stream().filter(mail -> mail.email().equals(email)).toList();
		}

	}

	@AfterEach
	void cleanUp() {
		for (String email : emails) {
			jdbcTemplate.update("delete from email_verification where email = ?", email);
			jdbcTemplate.update("delete from social_account where member_id in (select id from member where email = ?)",
					email);
			jdbcTemplate.update("delete from member where email = ?", email);
		}
	}

	private String newEmail() {
		String email = "reset-" + UUID.randomUUID() + "@test.com";
		emails.add(email);
		return email;
	}

	private ResultActions postJson(String path, String json) throws Exception {
		return mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).header("User-Agent", "test-agent")
				.content(json));
	}

	private void signUp(String email) throws Exception {
		postJson("/api/v1/auth/signup", "{\"email\":\"" + email + "\",\"password\":\"" + OLD
				+ "\",\"nickname\":\"보호자\",\"verificationToken\":\"" + signUpTokens.issue(email) + "\"}")
			.andExpect(status().isCreated());
	}

	// 실제 API로 비밀번호 찾기 보내기와 확인을 마치고 토큰을 받는다
	private String resetToken(String email) throws Exception {
		postJson("/api/v1/auth/email-verifications", "{\"email\":\"" + email + "\",\"purpose\":\"PASSWORD_RESET\"}")
			.andExpect(status().isAccepted());
		String body = postJson("/api/v1/auth/email-verifications/confirm", "{\"email\":\"" + email
				+ "\",\"purpose\":\"PASSWORD_RESET\",\"code\":\"" + mailbox.lastCodeTo(email) + "\"}")
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.verificationToken");
	}

	private ResultActions reset(String email, String token, String newPassword) throws Exception {
		return postJson("/api/v1/auth/password-reset", "{\"email\":\"" + email + "\",\"verificationToken\":\"" + token
				+ "\",\"newPassword\":\"" + newPassword + "\"}");
	}

	private ResultActions login(String email, String password) throws Exception {
		return postJson("/api/v1/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
	}

	@Test
	@DisplayName("#280-S10·S15 받은 토큰으로 바꾸면 204이고, 새 비밀번호로만 로그인되며, 인증 줄은 지워지고 \"변경\" 알림 메일이 간다")
	void resetPassword() throws Exception {
		String email = newEmail();
		signUp(email);
		String token = resetToken(email);

		reset(email.toUpperCase(), token, NEW).andExpect(status().isNoContent());

		login(email, NEW).andExpect(status().isOk());
		login(email, OLD).andExpect(status().isUnauthorized());
		assertThat(jdbcTemplate.queryForObject("select count(*) from email_verification where email = ?",
				Integer.class, email)).isZero();
		assertThat(mailbox.changedTo(email)).singleElement()
			.satisfies(mail -> {
				assertThat(mail.firstTime()).isFalse();
				assertThat(mail.origin().userAgent()).isEqualTo("test-agent");
			});
	}

	@Test
	@DisplayName("#280-S11 소셜로만 가입한 회원도 같은 흐름으로 비밀번호를 처음 정하고, 그 뒤 이메일·비밀번호로 로그인된다")
	void setPasswordForSocialOnlyMember() throws Exception {
		String email = newEmail();
		String nickname = "s" + UUID.randomUUID().toString().substring(0, 8);
		saveMemberPort.saveSocial(Member.registerSocial(email, nickname, "0001", Instant.now()), AuthProvider.KAKAO,
				"kakao-" + UUID.randomUUID());
		login(email, NEW).andExpect(status().isUnauthorized());

		String token = resetToken(email);
		assertThat(mailbox.codes.stream().filter(mail -> mail.email().equals(email)).toList())
			.singleElement().extracting(CodeMail::purpose).isEqualTo(VerificationPurpose.SET_PASSWORD);

		reset(email, token, NEW).andExpect(status().isNoContent());

		login(email, NEW).andExpect(status().isOk());
		assertThat(mailbox.changedTo(email)).singleElement().extracting(ChangedMail::firstTime).isEqualTo(true);
		// 소셜 계정 연결은 그대로 남는다
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from social_account where member_id = (select id from member where email = ?)",
				Integer.class, email)).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-S12 토큰이 틀렸거나, 이미 썼거나, 가입용(SIGNUP) 토큰이면 400 \"이메일 인증을 다시 해 주세요.\"이고 비밀번호가 바뀌지 않는다")
	void tokenMustMatch() throws Exception {
		String email = newEmail();
		signUp(email);

		reset(email, "not-a-real-token", NEW)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("이메일 인증을 다시 해 주세요."));
		// 같은 이메일의 가입용 토큰은 용도가 달라 쓸 수 없다
		reset(email, signUpTokens.issue(email), NEW).andExpect(status().isBadRequest());

		String token = resetToken(email);
		reset(email, token, NEW).andExpect(status().isNoContent());
		reset(email, token, "another789").andExpect(status().isBadRequest());

		login(email, NEW).andExpect(status().isOk());
		login(email, "another789").andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#280-S12 가입되지 않은 이메일은 가입된 이메일의 틀린 토큰과 같은 400이다")
	void strangerIsSameError() throws Exception {
		String stranger = newEmail();

		reset(stranger, "not-a-real-token", NEW)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("이메일 인증을 다시 해 주세요."));
	}

	@Test
	@DisplayName("#280-S13 새 비밀번호가 규칙에 맞지 않으면 가입과 같은 400이고, 토큰은 쓰이지 않아 맞는 비밀번호로 다시 바꿀 수 있다")
	void passwordRuleDoesNotUseToken() throws Exception {
		String email = newEmail();
		signUp(email);
		String token = resetToken(email);

		reset(email, token, "short")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("비밀번호는 8~72자로 입력해 주세요."));
		reset(email, token, "가".repeat(25))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("비밀번호가 너무 깁니다. 한글은 24자까지 쓸 수 있습니다."));

		reset(email, token, NEW).andExpect(status().isNoContent());
		login(email, NEW).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#280-S14 같은 토큰으로 바꾸기가 동시에 2번 와도 하나만 204이고 나머지는 400이다")
	void concurrentResetsWithSameToken() throws Exception {
		String email = newEmail();
		signUp(email);
		String token = resetToken(email);
		String[] passwords = { "first-pass1", "second-pass2" };
		ExecutorService pool = Executors.newFixedThreadPool(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<Integer>> results = new ArrayList<>();
			for (String password : passwords) {
				results.add(pool.submit(() -> {
					start.await();
					return reset(email, token, password).andReturn().getResponse().getStatus();
				}));
			}
			start.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> result : results) {
				statuses.add(result.get(30, TimeUnit.SECONDS));
			}
			assertThat(statuses).containsExactlyInAnyOrder(204, 400);
		}
		finally {
			pool.shutdownNow();
		}
		assertThat(mailbox.changedTo(email)).hasSize(1);
	}

}
