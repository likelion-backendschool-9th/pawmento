package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.answerVoid;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.SendPasswordChangeMailPort;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.application.service.VerificationCodes;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.VerificationPurpose;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

// #280-R8 비밀번호 찾기 전체 흐름: 보내기 → 메일의 번호로 확인 → 토큰으로 바꾸기 → 새 비밀번호로 로그인
@PawmentoSpringTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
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
	private VerificationCodes verificationCodes;

	private final FakeMailbox mailbox = new FakeMailbox();
	private final SwitchableBackgroundTasks backgroundTasks = new SwitchableBackgroundTasks();

	@Autowired
	private SendVerificationMailPort verificationMail;

	// 인증번호 메일과 변경 알림은 같은 SMTP 어댑터가 처리한다.
	@Autowired
	private SendPasswordChangeMailPort passwordChangeMail;

	@Autowired
	private BackgroundTaskPort backgroundTaskPort;

	@BeforeEach
	void captureMail() {
		doAnswer(answerVoid(mailbox::captureCode)).when(verificationMail).send(any(), any(), any(), any(), any());
		doAnswer(answerVoid(mailbox::captureChange)).when(passwordChangeMail).send(any(), anyBoolean(), any());
		doAnswer(answerVoid(backgroundTasks::run)).when(backgroundTaskPort).run(any());
	}

	// 맡긴 일을 그 자리에서 실행해, 응답이 오면 메일까지 끝나 있게 한다.
	// full이면 실제 실행기의 대기열이 가득 찼을 때처럼 맡긴 일을 버린다 (#280-S17)
	static class SwitchableBackgroundTasks implements BackgroundTaskPort {

		volatile boolean full;

		@Override
		public void run(Runnable task) {
			if (!full) {
				task.run();
			}
		}

	}

	record CodeMail(String email, VerificationPurpose purpose, String code) {
	}

	record ChangedMail(String email, boolean firstTime, MailRequestOrigin origin) {
	}

	static class FakeMailbox {

		final List<CodeMail> codes = new CopyOnWriteArrayList<>();

		final List<ChangedMail> changed = new CopyOnWriteArrayList<>();

		// 켜 두면 변경 알림 메일이 메일 서버 오류로 실패한다 (#280-S15)
		volatile boolean changedMailDown;

		void captureCode(String email, VerificationPurpose purpose, String code, Instant expiresAt,
				MailRequestOrigin origin) {
			codes.add(new CodeMail(email, purpose, code));
		}

		void captureChange(String email, boolean firstTime, MailRequestOrigin origin) {
			if (changedMailDown) {
				throw new VerificationMailUnavailableException(new IllegalStateException("smtp down"));
			}
			changed.add(new ChangedMail(email, firstTime, origin));
		}

		String lastCodeTo(String email) {
			return codesTo(email).getLast().code();
		}

		List<CodeMail> codesTo(String email) {
			return codes.stream().filter(mail -> mail.email().equals(email)).toList();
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

	private ResultActions sendCode(String email) throws Exception {
		return postJson("/api/v1/auth/email-verifications",
				"{\"email\":\"" + email + "\",\"purpose\":\"PASSWORD_RESET\"}");
	}

	// 실제 API로 비밀번호 찾기 보내기와 확인을 마치고 토큰을 받는다
	private String resetToken(String email) throws Exception {
		sendCode(email).andExpect(status().isAccepted());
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

	private Map<String, Object> verificationRow(String email) {
		return jdbcTemplate.queryForMap(
				"select token_hash, verified_at, failed_attempts, sent_at, send_date, send_count from email_verification where email = ?",
				email);
	}

	@Test
	@DisplayName("#280-S10·S15 받은 토큰으로 바꾸면 204이고, 새 비밀번호로만 로그인되며, \"변경\" 알림 메일이 한 통 간다")
	void resetPassword() throws Exception {
		String email = newEmail();
		signUp(email);
		String token = resetToken(email);

		reset(email.toUpperCase(), token, NEW).andExpect(status().isNoContent());

		login(email, NEW).andExpect(status().isOk());
		login(email, OLD).andExpect(status().isUnauthorized());
		assertThat(mailbox.changedTo(email)).singleElement()
			.satisfies(mail -> {
				assertThat(mail.firstTime()).isFalse();
				assertThat(mail.origin().userAgent()).isEqualTo("test-agent");
			});
	}

		@Test
	@DisplayName("#280-S10 바꾼 뒤에도 인증 줄의 보낸 시각·횟수는 남아, 다시 요청하면 같은 202이지만 번호 메일은 가지 않는다 (60초 안은 다시 받기 간격, 60초 뒤는 하루 5번 상한)")
	void resetKeepsSendHistory() throws Exception {
		String email = newEmail();
		signUp(email);
		// 같은 날 4번 보낸다. 다시 받기 간격은 보낸 시각을 61초 앞으로 당겨 넘긴다(날짜는 그대로)
		for (int i = 1; i <= 4; i++) {
			sendCode(email).andExpect(status().isAccepted());
			jdbcTemplate.update("update email_verification set sent_at = sent_at - interval '61 seconds' where email = ?",
					email);
		}
		// 5번째로 보낸 번호를 확인해 토큰을 받는다
		String token = resetToken(email);
		assertThat(mailbox.codesTo(email)).hasSize(5);
		// 다시 받기 간격의 기준이 되는 마지막 발송 시각
		Object lastSentAt = verificationRow(email).get("sent_at");

		reset(email, token, NEW).andExpect(status().isNoContent());

		// 토큰은 비워지고 옛 번호로 다시 확인할 수 없게 틀린 횟수가 최대다. 마지막 발송 시각·보낸 날짜·횟수는 그대로다
		Map<String, Object> row = verificationRow(email);
		assertThat(row.get("token_hash")).isNull();
		assertThat(row.get("verified_at")).isNull();
		assertThat(row.get("failed_attempts")).isEqualTo(5);
		assertThat(row.get("sent_at")).isEqualTo(lastSentAt);
		assertThat(row.get("send_date")).isNotNull();
		assertThat(row.get("send_count")).isEqualTo(5);

		// 60초 안: 다시 받기 간격에 걸려 처음 보내기로 처리되지 않는다
		sendCode(email).andExpect(status().isAccepted());
		assertThat(mailbox.codesTo(email)).hasSize(5);

		// 60초 뒤 같은 날: 하루 5번을 이미 채워 여전히 메일이 가지 않는다
		jdbcTemplate.update("update email_verification set sent_at = sent_at - interval '61 seconds' where email = ?",
				email);
		sendCode(email).andExpect(status().isAccepted());
		assertThat(mailbox.codesTo(email)).hasSize(5);
		assertThat(verificationRow(email).get("send_count")).isEqualTo(5);
	}

	@Test
	@DisplayName("#280-S11 [이관] 소셜로만 가입한 회원은 비밀번호 찾기로 비밀번호를 만들 수 없다. 보내기는 같은 202이지만 번호 줄도 메일도 없고, #891 전에 남은 처음 설정(SET_PASSWORD) 토큰으로 바꾸어도 400이다 (고침 #891)")
	void socialOnlyMemberCannotCreatePassword() throws Exception {
		String email = newEmail();
		String nickname = "s" + UUID.randomUUID().toString().substring(0, 8);
		saveMemberPort.saveSocial(Member.registerSocial(email, nickname, "0001", Instant.now()), AuthProvider.KAKAO,
				"kakao-" + UUID.randomUUID());

		// 가입되지 않은 이메일과 같은 202이고 번호 줄도 메일도 없다
		sendCode(email).andExpect(status().isAccepted());
		assertThat(mailbox.codesTo(email)).isEmpty();
		assertThat(jdbcTemplate.queryForObject("select count(*) from email_verification where email = ?",
				Integer.class, email)).isZero();

		// #891 전 DB에는 SET_PASSWORD 줄이 남아 있을 수 있다. 지금 스키마는 그 용도를 받지 않아, 옛 DB처럼 용도 검사를 잠시 풀고 넣는다
		String leftover = verificationCodes.newToken();
		jdbcTemplate.execute("alter table email_verification drop constraint if exists email_verification_purpose_check");
		try {
			jdbcTemplate.update("""
					insert into email_verification (email, purpose, code_hash, send_id, failed_attempts, code_expires_at,
						sent_at, verified_at, token_hash, token_expires_at)
					values (?, 'SET_PASSWORD', ?, ?, 0, now() + interval '5 minutes', now(), now(), ?,
						now() + interval '30 minutes')
					""", email, verificationCodes.hash("000000"), UUID.randomUUID().toString(),
					verificationCodes.hash(leftover));
			reset(email, leftover, NEW)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("이메일 인증을 다시 해 주세요."));
		} finally {
			jdbcTemplate.update("delete from email_verification where purpose = 'SET_PASSWORD'");
			jdbcTemplate.execute("""
					alter table email_verification add constraint email_verification_purpose_check
						check (purpose in ('SIGNUP', 'PASSWORD_RESET'))
					""");
		}

		login(email, NEW).andExpect(status().isUnauthorized());
		assertThat(mailbox.changedTo(email)).isEmpty();
		assertThat(jdbcTemplate.queryForObject("select password_hash from member where email = ?", String.class,
				email)).isNull();
		// 소셜 계정 연결은 그대로 남는다
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from social_account where member_id = (select id from member where email = ?)",
				Integer.class, email)).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-S12 토큰이 비었거나, 틀렸거나, 이미 썼거나, 가입용(SIGNUP) 토큰이면 400 \"이메일 인증을 다시 해 주세요.\"이고 비밀번호도 알림 메일도 그대로다")
	void tokenMustMatch() throws Exception {
		String email = newEmail();
		signUp(email);

		reset(email, "", NEW)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("이메일 인증을 다시 해 주세요."));
		reset(email, "not-a-real-token", NEW)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.message").value("이메일 인증을 다시 해 주세요."));
		// 같은 이메일의 가입용 토큰은 용도가 달라 쓸 수 없다
		reset(email, signUpTokens.issue(email), NEW).andExpect(status().isBadRequest());
		login(email, OLD).andExpect(status().isOk());
		assertThat(mailbox.changedTo(email)).isEmpty();

		String token = resetToken(email);
		reset(email, token, NEW).andExpect(status().isNoContent());
		reset(email, token, "another789").andExpect(status().isBadRequest());

		login(email, NEW).andExpect(status().isOk());
		login(email, "another789").andExpect(status().isUnauthorized());
		// 거절된 요청은 알림을 보내지 않는다. 성공한 한 번의 알림만 있다
		assertThat(mailbox.changedTo(email)).hasSize(1);
	}

	@Test
	@DisplayName("#280-S12 가입되지 않은 이메일은 가입된 이메일의 틀린 토큰과 같은 400이고 알림 메일도 없다")
	void strangerIsSameError() throws Exception {
		String stranger = newEmail();

		reset(stranger, "not-a-real-token", NEW)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("이메일 인증을 다시 해 주세요."));
		assertThat(mailbox.changedTo(stranger)).isEmpty();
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

	@Test
	@DisplayName("#280-S15 [외부] 알림 메일이 실패해도 204이고 비밀번호는 바뀌어 있으며 경고 로그가 남는다")
	void mailFailureKeepsChange(CapturedOutput output) throws Exception {
		String email = newEmail();
		signUp(email);
		String token = resetToken(email);
		mailbox.changedMailDown = true;

		reset(email, token, NEW).andExpect(status().isNoContent());

		login(email, NEW).andExpect(status().isOk());
		login(email, OLD).andExpect(status().isUnauthorized());
		assertThat(output).contains("Password changed mail could not be sent");
	}

	@Test
	@DisplayName("#280-S15 뒤에서 하는 일의 대기열이 가득 차도 변경 알림 메일은 한 통 간다 (S17로 버려지는 것은 인증번호 보내기뿐)")
	void changedMailIsNotDroppedWhenBackgroundIsFull() throws Exception {
		String email = newEmail();
		signUp(email);
		String token = resetToken(email);
		backgroundTasks.full = true;

		reset(email, token, NEW).andExpect(status().isNoContent());

		assertThat(mailbox.changedTo(email)).singleElement().extracting(ChangedMail::firstTime).isEqualTo(false);
	}

}
