package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.adapter.in.web.RestoreCookie;
import com.pawmento.member.application.port.out.SocialProfile;
import com.pawmento.member.application.service.RestoreTokens;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/member/withdrawal.md의 3. 보관 중 로그인 → 복구 안내(#155-R3)에 있다.
// 탈퇴 시각을 DB에서 직접 정해 보관 기간의 어디쯤인지 만든다. 탈퇴 요청 자체는 WithdrawalScenarioTest가 본다
@Import({ TestcontainersConfiguration.class, SocialLoginScenarioTest.FakeSocialConfig.class })
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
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
	private SocialLoginScenarioTest.FakeSocialProfiles socialProfiles;

	@Autowired
	private RestoreTokens restoreTokens;

	@Test
	@DisplayName("#155-S8 탈퇴한 지 10일 된 회원이 맞는 비밀번호로 로그인하면 409 WITHDRAWAL_PENDING과 복구 쿠키를 받고 ACCESS_TOKEN은 없다. 마감 5분 전이면 쿠키도 5분 안에 끝난다")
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

	// 탈퇴 API와 같은 상태로 만든다: WITHDRAWN, 탈퇴 시각, 세대 1 → 2
	private void withdrawAt(Long memberId, Instant withdrawnAt) {
		jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1 "
				+ "where id = ?", Timestamp.from(withdrawnAt), memberId);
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
		socialProfiles.willReturn(code, new SocialProfile(AuthProvider.GOOGLE, sub, email, "보호자"));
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
