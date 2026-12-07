package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.adapter.in.web.RestoreCookie;
import com.pawmento.member.application.exception.SocialLoginFailedException;
import com.pawmento.member.application.port.out.EncryptSocialTokenPort;
import com.pawmento.member.application.port.out.LoadSocialProfilePort;
import com.pawmento.member.application.port.out.SocialProfile;
import com.pawmento.member.application.service.RestoreTokens;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/withdrawal.md의 3. 보관 중 로그인 → 복구 안내(#155-R3), 4. 복구(#155-R4), 5. 보관 중 가입 막기(#155-R5, S28 포함)에 있다.
// 탈퇴 시각을 DB에서 직접 정해 보관 기간의 어디쯤인지 만든다. 탈퇴 요청 자체는 WithdrawalScenarioTest가 본다
@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.oauth.token-key=test-only-social-token-key")
@AutoConfigureMockMvc
class WithdrawalRestoreScenarioTest {

	private static final String PASSWORD = "correct-password";
	private static final String REDIRECT_URI = "http://localhost:3000/auth/callback/google";
	private static final Duration RETENTION = Duration.ofDays(30);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private LoadSocialProfilePort socialProfiles;

	@Autowired
	private RestoreTokens restoreTokens;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Autowired
	private EncryptSocialTokenPort socialTokenCipher;

	@BeforeEach
	void rejectUnknownSocialCodes() {
		doThrow(new SocialLoginFailedException("구글 로그인에 실패했습니다. 다시 시도해 주세요."))
			.when(socialProfiles).load(any(), any(), any(), any());
	}

	@Test
	@DisplayName("#155-S8 탈퇴한 지 10일 된 회원이 맞는 비밀번호로 로그인하면 409 WITHDRAWAL_PENDING과 복구 쿠키를 받고 ACCESS_TOKEN은 없다. 마감 5분 전이면 쿠키도 5분 안에 끝난다. 본문에 탈퇴 시각과 복구 마감이 있다 (고침 #904)")
	void emailLoginOffersRestore() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));

		MockHttpServletResponse response = login(email, PASSWORD)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("WITHDRAWAL_PENDING"))
			.andReturn().getResponse();

		assertThat(response.getCookie(AccessTokenCookie.NAME)).isNull();
		String setCookie = restoreSetCookie(response);
		assertThat(setCookie).contains("HttpOnly", "SameSite=Lax", "Path=/api/v1/auth/restore", "Max-Age=600");
		// 원문이 아니라 해시를, 탈퇴 뒤 세대(2)와 함께 저장한다
		String token = response.getCookie(RestoreCookie.NAME).getValue();
		Map<String, Object> saved = jdbcTemplate.queryForMap(
				"select token_hash, auth_version, expires_at from member_restore_token where member_id = ?", memberId);
		assertThat(saved.get("token_hash")).isEqualTo(restoreTokens.hash(token));
		assertThat(saved.get("auth_version")).isEqualTo(2);
		// 본문의 복구 키는 그 토큰에서 만든 공개 값이고 저장 해시와 다르다 (#701-S7)
		String restoreKey = com.jayway.jsonpath.JsonPath.read(response.getContentAsString(), "$.restoreKey");
		assertThat(restoreKey).isEqualTo(restoreTokens.key(token)).isNotEqualTo(saved.get("token_hash"));
		// 복구 창이 보여 줄 탈퇴 시각과 복구 마감(탈퇴 + 30일) (#904-S1)
		Instant withdrawnAt = jdbcTemplate.queryForObject(
				"select withdrawn_at from member where id = ?", Timestamp.class, memberId).toInstant();
		String body = response.getContentAsString();
		String withdrawnAtInBody = com.jayway.jsonpath.JsonPath.read(body, "$.withdrawnAt");
		String deadlineInBody = com.jayway.jsonpath.JsonPath.read(body, "$.restoreDeadline");
		assertThat(Instant.parse(withdrawnAtInBody)).isEqualTo(withdrawnAt);
		assertThat(Instant.parse(deadlineInBody)).isEqualTo(withdrawnAt.plus(RETENTION));

		// 마감 5분 전이면 10분이 아니라 마감까지만 쓸 수 있다
		String nearDeadline = uniqueEmail();
		Long nearId = signUp(nearDeadline);
		withdrawAt(nearId, Instant.now().minus(RETENTION).plus(Duration.ofMinutes(5)));
		MockHttpServletResponse near = login(nearDeadline, PASSWORD).andExpect(status().isConflict()).andReturn().getResponse();
		assertThat(maxAge(restoreSetCookie(near))).as("마감 5분 전 쿠키 유효 시간(초)").isBetween(250L, 300L);
		Timestamp expiresAt = jdbcTemplate.queryForObject(
				"select expires_at from member_restore_token where member_id = ?", Timestamp.class, nearId);
		assertThat(expiresAt.toInstant()).as("마감 5분 전 토큰 만료 시각")
			.isBeforeOrEqualTo(Instant.now().plus(Duration.ofMinutes(5)));
	}

	@Test
	@DisplayName("#155-S9 구글로만 가입한 회원이 탈퇴한 지 10일 뒤 같은 구글 계정으로 로그인하면 새로 가입하지 않고 409 WITHDRAWAL_PENDING과 복구 쿠키를 받는다")
	void socialLoginOffersRestore() throws Exception {
		String email = uniqueEmail();
		String code = google(uniqueSub(), email);
		socialLogin(code).andExpect(status().isOk());
		Long memberId = memberIdOf(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));

		MockHttpServletResponse response = socialLogin(code)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("WITHDRAWAL_PENDING"))
			.andReturn().getResponse();

		assertThat(response.getCookie(AccessTokenCookie.NAME)).isNull();
		assertThat(restoreSetCookie(response)).contains("HttpOnly", "Path=/api/v1/auth/restore");
		assertThat(jdbcTemplate.queryForObject("select count(*) from member where email = ?", Long.class, email))
			.isEqualTo(1L);
	}

	@Test
	@DisplayName("#155-S10 탈퇴 대기 회원이 틀린 비밀번호로 로그인하면 401이고 복구 쿠키가 없으며 복구 토큰도 저장되지 않는다")
	void wrongPasswordHidesWithdrawal() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));

		MockHttpServletResponse response = login(email, "wrong-password")
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andReturn().getResponse();

		assertThat(response.getCookie(RestoreCookie.NAME)).isNull();
		assertThat(restoreTokenCount(memberId)).isZero();
	}

	@Test
	@DisplayName("#155-S22 탈퇴한 지 30일 1시간 지난 회원은 하드 삭제 전이라도 맞는 비밀번호·소셜 로그인 모두 401이고 복구 쿠키가 없다")
	void afterDeadlineIsLikeNoAccount() throws Exception {
		Instant pastDeadline = Instant.now().minus(RETENTION).minus(Duration.ofHours(1));

		String email = uniqueEmail();
		Long local = signUp(email);
		withdrawAt(local, pastDeadline);
		MockHttpServletResponse localResponse = login(email, PASSWORD)
			.andExpect(status().isUnauthorized()).andReturn().getResponse();
		assertThat(localResponse.getCookie(RestoreCookie.NAME)).as("이메일 로그인 복구 쿠키").isNull();

		String socialEmail = uniqueEmail();
		String code = google(uniqueSub(), socialEmail);
		socialLogin(code).andExpect(status().isOk());
		Long social = memberIdOf(socialEmail);
		withdrawAt(social, pastDeadline);
		MockHttpServletResponse socialResponse = socialLogin(code)
			.andExpect(status().isUnauthorized()).andReturn().getResponse();
		assertThat(socialResponse.getCookie(RestoreCookie.NAME)).as("소셜 로그인 복구 쿠키").isNull();

		assertThat(restoreTokenCount(local) + restoreTokenCount(social)).as("저장된 복구 토큰").isZero();
	}

	@Test
	@DisplayName("#155-S11 복구 쿠키로 복구하면 200과 새 ACCESS_TOKEN을 받고 복구 쿠키는 지워지며, 회원은 ACTIVE·세대 2 그대로이고 탈퇴 전 토큰은 계속 401이다")
	void restoreBringsMemberBack() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		Cookie beforeWithdrawal = accessCookie(login(email, PASSWORD).andExpect(status().isOk()).andReturn().getResponse());
		mockMvc.perform(delete("/api/v1/members/me").cookie(beforeWithdrawal).contentType(MediaType.APPLICATION_JSON)
				.content("{\"memberId\":" + memberId + ",\"password\":\"" + PASSWORD + "\"}"))
			.andExpect(status().isNoContent());
		Cookie restore = restoreCookieOf(login(email, PASSWORD).andExpect(status().isConflict()).andReturn().getResponse());

		MockHttpServletResponse response = restore(restore)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(memberId.intValue()))
			.andExpect(jsonPath("$.email").value(email))
			.andReturn().getResponse();

		assertThat(restoreSetCookie(response)).contains("Max-Age=0", "Path=/api/v1/auth/restore");
		Cookie afterRestore = accessCookie(response);
		Map<String, Object> row = memberRow(memberId);
		assertThat(row.get("status")).isEqualTo("ACTIVE");
		assertThat(row.get("withdrawn_at")).isNull();
		assertThat(row.get("auth_version")).isEqualTo(2);
		assertThat(restoreTokenCount(memberId)).isZero();
		mockMvc.perform(get("/api/v1/members/me").cookie(afterRestore)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/members/me").cookie(beforeWithdrawal)).andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#155-S12 쿠키 없이, 만료된 쿠키로, 이미 한 번 쓴 쿠키로 복구하면 모두 403 FORBIDDEN이고 상태가 바뀌지 않는다")
	void restoreRejectsMissingExpiredOrUsedCookie() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));

		mockMvc.perform(post("/api/v1/auth/restore").contentType(MediaType.APPLICATION_JSON)
				.content("{\"restoreKey\":\"0123456789abcdef0123456789abcdef\"}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		assertThat(memberRow(memberId).get("status")).as("쿠키 없음").isEqualTo("WITHDRAWN");

		Cookie expired = restoreCookieOf(login(email, PASSWORD).andReturn().getResponse());
		jdbcTemplate.update("update member_restore_token set expires_at = ? where token_hash = ?",
				Timestamp.from(Instant.now().minusSeconds(1)), restoreTokens.hash(expired.getValue()));
		restore(expired).andExpect(status().isForbidden());
		assertThat(memberRow(memberId).get("status")).as("만료된 쿠키").isEqualTo("WITHDRAWN");

		Cookie once = restoreCookieOf(login(email, PASSWORD).andReturn().getResponse());
		restore(once).andExpect(status().isOk());
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(1)));
		restore(once).andExpect(status().isForbidden());
		assertThat(memberRow(memberId).get("status")).as("이미 쓴 쿠키").isEqualTo("WITHDRAWN");
	}

	@Test
	@DisplayName("#155-S12 같은 탈퇴에서 받은 T1으로 복구하고 다시 탈퇴하면, 그 전에 받은 T2로는 403이고 WITHDRAWN 그대로다")
	void restoreRejectsTokenFromEarlierWithdrawal() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));
		Cookie t1 = restoreCookieOf(login(email, PASSWORD).andReturn().getResponse());
		Cookie t2 = restoreCookieOf(login(email, PASSWORD).andReturn().getResponse());

		restore(t1).andExpect(status().isOk());
		withdrawAt(memberId, Instant.now());
		restore(t2).andExpect(status().isForbidden());

		Map<String, Object> row = memberRow(memberId);
		assertThat(row.get("status")).isEqualTo("WITHDRAWN");
		assertThat(row.get("auth_version")).isEqualTo(3);
	}

	@Test
	@DisplayName("#155-S12 [동시성] 같은 탈퇴에서 받은 T1·T2로 복구가 동시에 오면 하나만 200이고 다른 하나는 403이며, ACCESS_TOKEN도 한 번만 나간다")
	void concurrentRestoreHappensOnce() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));
		Cookie t1 = restoreCookieOf(login(email, PASSWORD).andReturn().getResponse());
		Cookie t2 = restoreCookieOf(login(email, PASSWORD).andReturn().getResponse());

		// 두 복구가 회원 행 잠금 앞에서 함께 기다리게 한 뒤 동시에 풀어 준다
		TransactionStatus holder = transactionManager.getTransaction(TransactionDefinition.withDefaults());
		ExecutorService executor = Executors.newFixedThreadPool(2);
		List<MockHttpServletResponse> responses;
		try {
			jdbcTemplate.update("update member set nickname = nickname where id = ?", memberId);
			Future<MockHttpServletResponse> first = executor.submit(() -> restore(t1).andReturn().getResponse());
			Future<MockHttpServletResponse> second = executor.submit(() -> restore(t2).andReturn().getResponse());
			awaitLockWaiters(2);
			transactionManager.commit(holder);
			responses = List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
		}
		finally {
			if (!holder.isCompleted()) {
				transactionManager.rollback(holder);
			}
			executor.shutdownNow();
		}

		assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 403);
		assertThat(responses).filteredOn(response -> response.getCookie(AccessTokenCookie.NAME) != null)
			.as("ACCESS_TOKEN을 받은 응답").hasSize(1);
		assertThat(memberRow(memberId).get("status")).isEqualTo("ACTIVE");
		assertThat(restoreTokenCount(memberId)).isZero();
	}

	@Test
	@DisplayName("#155-S18 마감 5분 전에 받은 복구 쿠키로 마감이 지난 뒤 복구하면, 하드 삭제 전이라도 403이고 상태가 바뀌지 않는다")
	void restoreAfterDeadlineIsRejected() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		withdrawAt(memberId, Instant.now().minus(RETENTION).plus(Duration.ofMinutes(5)));
		Cookie restore = restoreCookieOf(login(email, PASSWORD).andExpect(status().isConflict()).andReturn().getResponse());

		// 시간이 흘러 마감이 지난 것과 같게, 토큰 만료는 그대로 두고 탈퇴 시각만 앞당긴다
		jdbcTemplate.update("update member set withdrawn_at = ? where id = ?",
				Timestamp.from(Instant.now().minus(RETENTION).minus(Duration.ofMinutes(1))), memberId);
		restore(restore).andExpect(status().isForbidden());

		Map<String, Object> row = memberRow(memberId);
		assertThat(row.get("status")).isEqualTo("WITHDRAWN");
		assertThat(row.get("auth_version")).isEqualTo(2);
	}

	@Test
	@DisplayName("#155-S13 탈퇴 대기 회원의 이메일로 가입용 인증번호를 받거나 가입하면 409 CONFLICT와 복구 안내를 받고 새 회원이 생기지 않는다")
	void signUpWithWithdrawnEmailGuidesToRestore() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));

		mockMvc.perform(post("/api/v1/auth/email-verifications").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"purpose\":\"SIGNUP\"}".formatted(email)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value(containsString("기존 가입 방법으로 로그인해 복구할 수 있어요")));
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"다시가입","verificationToken":"%s"}
						""".formatted(email, PASSWORD, signUpTokens.issue(email))))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value(containsString("기존 가입 방법으로 로그인해 복구할 수 있어요")));

		assertThat(memberCount(email)).isEqualTo(1L);
		assertThat(memberRow(memberId).get("status")).isEqualTo("WITHDRAWN");
	}

	@Test
	@DisplayName("#155-S13 구글로 가입해 탈퇴 대기 중인 이메일로 카카오 첫 로그인을 해도 같은 409와 복구 안내이고, 새 회원·카카오 연결이 생기지 않는다")
	void socialSignUpWithWithdrawnEmailGuidesToRestore() throws Exception {
		String email = uniqueEmail();
		socialLogin(google(uniqueSub(), email)).andExpect(status().isOk());
		Long memberId = memberIdOf(email);
		withdrawAt(memberId, Instant.now().minus(Duration.ofDays(10)));

		String kakao = "code-" + UUID.randomUUID();
		doReturn(new SocialProfile(AuthProvider.KAKAO, "kakao-" + UUID.randomUUID(), email, "보호자"))
			.when(socialProfiles).load(any(), eq(kakao), any(), any());
		mockMvc.perform(post("/api/v1/auth/oauth/kakao").contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\":\"%s\",\"redirectUri\":\"%s\"}".formatted(kakao, REDIRECT_URI)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value(containsString("기존 가입 방법으로 로그인해 복구할 수 있어요")));

		assertThat(memberCount(email)).isEqualTo(1L);
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from social_account where member_id = ? and provider = 'KAKAO'", Long.class, memberId))
			.isZero();
	}

	@Test
	@DisplayName("#155-S28 구글이 refresh 토큰을 주면 소셜 계정에 암호문으로 저장되고 같은 키로 풀면 원문과 같으며, 토큰 없이 다시 로그인해도 저장된 값은 남는다")
	void googleRefreshTokenIsStoredEncrypted() throws Exception {
		String email = uniqueEmail();
		String sub = uniqueSub();
		String first = "code-" + UUID.randomUUID();
		doReturn(new SocialProfile(AuthProvider.GOOGLE, sub, email, "보호자", "refresh-token-1"))
			.when(socialProfiles).load(any(), eq(first), any(), any());
		socialLogin(first).andExpect(status().isOk());

		String stored = storedRefreshToken(sub);
		assertThat(stored).isNotNull().doesNotContain("refresh-token-1");
		assertThat(socialTokenCipher.decrypt(stored)).contains("refresh-token-1");

		// 이미 동의한 구글 회원은 refresh 토큰 없이 돌아온다
		socialLogin(google(sub, email)).andExpect(status().isOk());
		assertThat(storedRefreshToken(sub)).isEqualTo(stored);
	}

	@Test
	@DisplayName("#701-S7 [권한] 다른 탭에서 다른 탈퇴 계정의 복구 안내를 받아 쿠키가 바뀌면 먼저 연 창의 키로는 복구하지 않고, 바뀐 쿠키의 복구는 그대로 된다")
	void restoreKeyBindsTheLoginAttempt() throws Exception {
		String first = uniqueEmail();
		String second = uniqueEmail();
		Long firstId = signUp(first);
		Long secondId = signUp(second);
		withdrawAt(firstId, Instant.now().minus(Duration.ofDays(10)));
		withdrawAt(secondId, Instant.now().minus(Duration.ofDays(10)));

		MockHttpServletResponse firstGuide = login(first, PASSWORD).andExpect(status().isConflict()).andReturn().getResponse();
		String firstKey = com.jayway.jsonpath.JsonPath.read(firstGuide.getContentAsString(), "$.restoreKey");
		// 다른 탭의 로그인으로 탭이 함께 쓰는 복구 쿠키가 두 번째 계정의 것으로 바뀐다
		Cookie shared = restoreCookieOf(login(second, PASSWORD).andExpect(status().isConflict()).andReturn().getResponse());

		restore(shared, firstKey).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
		assertThat(memberRow(firstId).get("status")).as("첫 계정").isEqualTo("WITHDRAWN");
		assertThat(memberRow(secondId).get("status")).as("쿠키의 계정도 그대로").isEqualTo("WITHDRAWN");
		mockMvc.perform(post("/api/v1/auth/restore").cookie(shared).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		restore(shared).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(secondId));
		assertThat(memberRow(firstId).get("status")).as("첫 계정은 다시 로그인해야 복구").isEqualTo("WITHDRAWN");
	}

	private String storedRefreshToken(String sub) {
		return jdbcTemplate.queryForObject(
				"select encrypted_refresh_token from social_account where provider = 'GOOGLE' and provider_user_id = ?",
				String.class, sub);
	}

	// 탈퇴 API와 같은 상태로 만든다: WITHDRAWN, 탈퇴 시각, 세대 1 → 2
	private void withdrawAt(Long memberId, Instant withdrawnAt) {
		jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(withdrawnAt), memberId);
	}

	// 화면처럼 복구 안내(409)에서 받은 키를 본문에 싣는다. 키는 그 쿠키의 토큰에서 만든 값이다 (#701-S7)
	private ResultActions restore(Cookie restoreCookie) throws Exception {
		return restore(restoreCookie, restoreTokens.key(restoreCookie.getValue()));
	}

	private ResultActions restore(Cookie restoreCookie, String restoreKey) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/restore").cookie(restoreCookie).contentType(MediaType.APPLICATION_JSON)
				.content("{\"restoreKey\":\"" + restoreKey + "\"}"));
	}

	private Cookie restoreCookieOf(MockHttpServletResponse response) {
		Cookie cookie = response.getCookie(RestoreCookie.NAME);
		assertThat(cookie).as("복구 쿠키").isNotNull();
		return new Cookie(RestoreCookie.NAME, cookie.getValue());
	}

	private Cookie accessCookie(MockHttpServletResponse response) {
		Cookie cookie = response.getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).as("ACCESS_TOKEN 쿠키").isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	private Map<String, Object> memberRow(Long memberId) {
		return jdbcTemplate.queryForMap("select status, withdrawn_at, auth_version from member where id = ?", memberId);
	}

	// 다른 스레드의 요청들이 회원 행 잠금을 기다리기 시작할 때까지 기다린다
	private void awaitLockWaiters(int count) throws InterruptedException {
		for (int i = 0; i < 100; i++) {
			// 같은 트랜잭션 안에서는 pg_stat_activity가 처음 읽은 값으로 고정된다. 조회할 때마다 새로 읽게 한다
			jdbcTemplate.queryForObject("select pg_stat_clear_snapshot()", Object.class);
			Integer waiting = jdbcTemplate.queryForObject(
					"select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
					Integer.class);
			if (waiting != null && waiting >= count) {
				return;
			}
			Thread.sleep(50);
		}
		throw new AssertionError("복구 요청 " + count + "개가 회원 행 잠금을 기다리지 않았다");
	}

	private String restoreSetCookie(MockHttpServletResponse response) {
		List<String> headers = response.getHeaders(HttpHeaders.SET_COOKIE);
		return headers.stream().filter(header -> header.startsWith(RestoreCookie.NAME + "=")).findFirst()
			.orElseThrow(() -> new AssertionError("복구 쿠키가 없다: " + headers));
	}

	private static long maxAge(String setCookie) {
		for (String part : setCookie.split(";")) {
			String trimmed = part.strip();
			if (trimmed.startsWith("Max-Age=")) {
				return Long.parseLong(trimmed.substring("Max-Age=".length()));
			}
		}
		throw new AssertionError("Max-Age가 없다: " + setCookie);
	}

	private long restoreTokenCount(Long memberId) {
		return jdbcTemplate.queryForObject("select count(*) from member_restore_token where member_id = ?", Long.class,
				memberId);
	}

	private long memberCount(String email) {
		return jdbcTemplate.queryForObject("select count(*) from member where email = ?", Long.class, email);
	}

	private Long memberIdOf(String email) {
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private Long signUp(String email) throws Exception {
		String body = mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"%s","verificationToken":"%s"}
						""".formatted(email, PASSWORD, "복구" + UUID.randomUUID().toString().substring(0, 6),
						signUpTokens.issue(email))))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		Number id = com.jayway.jsonpath.JsonPath.read(body, "$.id");
		return id.longValue();
	}

	private ResultActions login(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
	}

	// code 하나에 구글 프로필 하나를 정해 두고 그 code를 돌려준다. 같은 code로 다시 로그인하면 같은 구글 계정이다
	private String google(String sub, String email) {
		String code = "code-" + UUID.randomUUID();
		doReturn(new SocialProfile(AuthProvider.GOOGLE, sub, email, "보호자"))
			.when(socialProfiles).load(any(), eq(code), any(), any());
		return code;
	}

	private ResultActions socialLogin(String code) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/oauth/google").contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\",\"redirectUri\":\"%s\"}".formatted(code, REDIRECT_URI)));
	}

	private static String uniqueSub() {
		return "google-" + UUID.randomUUID();
	}

	private static String uniqueEmail() {
		return "restore-" + UUID.randomUUID() + "@example.com";
	}

}
