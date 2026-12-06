package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.exception.SocialLoginFailedException;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.out.LoadSocialProfilePort;
import com.pawmento.member.application.port.out.SocialProfile;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/signup-consent.md의 3. 동의 전에는 막기(#506-R3)와 4. 동의하기(#506-R4)에 있다.
// 막기는 기본으로 꺼져 있어 이 테스트만 켠다. 카카오 제공자만 가짜로 바꾸고 HTTP·보안·DB는 실제로 확인한다.
// 막히는 API의 예로 반려동물 목록(GET /api/v1/pets)을 부른다
@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.member.consent-gate.enabled=true")
@AutoConfigureMockMvc
class ConsentGateScenarioTest {

	private static final String REQUIRED = """
			{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14"]}""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private LoadSocialProfilePort socialProfiles;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private HardDeleteWithdrawnMembersUseCase hardDelete;

	@BeforeEach
	void rejectUnknownSocialCodes() {
		doThrow(new SocialLoginFailedException("카카오 로그인에 실패했습니다. 다시 시도해 주세요."))
			.when(socialProfiles).load(any(), any(), any(), any());
	}

	@Test
	@DisplayName("#506-S5 막기가 켜진 뒤 카카오로 처음 로그인하면 동의 대기(0)이고, 다른 API는 403 CONSENT_REQUIRED, 내 정보는 consentRequired: true다")
	void firstSocialLoginIsBlocked() throws Exception {
		String email = newEmail();
		MvcResult login = kakaoLogin("kakao-" + UUID.randomUUID(), email)
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.consentRequired").value(true))
			.andReturn();
		Cookie cookie = accessTokenCookie(login);

		assertThat(consentVersionOf(email)).as("소셜 첫 가입의 동의 버전").isZero();
		mockMvc.perform(get("/api/v1/pets").cookie(cookie))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("CONSENT_REQUIRED"))
			.andExpect(jsonPath("$.message").value("약관 동의가 필요합니다."));
		mockMvc.perform(get("/api/v1/members/me").cookie(cookie))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.consentRequired").value(true));
	}

	@Test
	@DisplayName("#506-S6 막힌 회원도 정책 조회·탈퇴·로그아웃은 403 없이 지나가고, 로그인 없이 부르는 공개 API도 그대로다")
	void allowedApisPassTheGate() throws Exception {
		Cookie cookie = accessTokenCookie(kakaoLogin("kakao-" + UUID.randomUUID(), newEmail()).andReturn());

		mockMvc.perform(get("/api/v1/consents/policy").cookie(cookie)).andExpect(status().isOk());
		// 본인 확인 값을 비워 보내 탈퇴는 되지 않게 한다. 막기에 걸리지 않았으면 탈퇴 API가 400으로 답한다
		mockMvc.perform(delete("/api/v1/members/me").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
				.content("{}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
		mockMvc.perform(post("/api/v1/auth/logout").cookie(cookie).contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isNoContent());
		// 로그인 없이 부르는 공개 API는 막기와 상관없다
		mockMvc.perform(get("/api/v1/consents/policy")).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#506-S7 동의 기록이 없는(null) 이메일 회원은 로그인은 되지만 consentRequired: true이고 다른 API는 막힌다")
	void memberWithoutConsentIsBlocked() throws Exception {
		String email = newEmail();
		signUpWithoutConsent(email);
		assertThat(consentVersionOf(email)).as("동의 없이 가입한 회원").isNull();

		MvcResult login = login(email).andExpect(status().isOk())
			.andExpect(jsonPath("$.consentRequired").value(true))
			.andReturn();

		mockMvc.perform(get("/api/v1/pets").cookie(accessTokenCookie(login)))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("CONSENT_REQUIRED"));
	}

	@Test
	@DisplayName("#506-S8 지금 버전에 동의한 회원은 막히지 않고, 동의 버전이 지금과 다르면(약관 개정) 같은 쿠키로도 막힌다")
	void outdatedConsentIsBlocked() throws Exception {
		String email = newEmail();
		signUpWithoutConsent(email);
		jdbcTemplate.update("update member set consent_version = 1 where email = ?", email);
		Cookie cookie = accessTokenCookie(login(email).andExpect(jsonPath("$.consentRequired").value(false))
			.andReturn());
		mockMvc.perform(get("/api/v1/pets").cookie(cookie)).andExpect(status().isOk());

		// 지금 버전이 1이라 서버 버전을 올릴 수 없어, 회원의 동의 버전을 지금과 다른 값으로 바꿔 개정을 흉내 낸다.
		// 막기는 요청마다 DB를 보므로 다시 로그인하지 않아도 막힌다
		jdbcTemplate.update("update member set consent_version = 2 where email = ?", email);
		mockMvc.perform(get("/api/v1/pets").cookie(cookie))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("CONSENT_REQUIRED"));
	}

	@Test
	@DisplayName("#506-S9 막힌 회원이 필수 3개에 동의하면 204이고 동의 버전 1·이력 3줄이 남으며, 다시 로그인하지 않아도 같은 쿠키로 다른 API가 된다")
	void agreeUnblocks() throws Exception {
		String email = newEmail();
		Cookie cookie = accessTokenCookie(kakaoLogin("kakao-" + UUID.randomUUID(), email).andReturn());

		agree(cookie, REQUIRED).andExpect(status().isNoContent());

		assertThat(consentVersionOf(email)).isEqualTo(1);
		assertThat(locationConsentVersionOf(email)).as("위치정보는 보내지 않음").isNull();
		assertThat(consentRowCount(email)).as("동의 이력").isEqualTo(3);
		mockMvc.perform(get("/api/v1/pets").cookie(cookie)).andExpect(status().isOk());
		mockMvc.perform(get("/api/v1/members/me").cookie(cookie))
			.andExpect(jsonPath("$.consentRequired").value(false));
	}

	@Test
	@DisplayName("#506-S9 동의하기에서 필수가 빠지면 400(S3), 옛 버전이면 409(S4)이고 막힘은 풀리지 않는다")
	void agreeRejectsLikeSignUp() throws Exception {
		String email = newEmail();
		Cookie cookie = accessTokenCookie(kakaoLogin("kakao-" + UUID.randomUUID(), email).andReturn());

		agree(cookie, """
				{"version":1,"agreed":["TERMS_OF_SERVICE","AGE_14"]}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("필수 약관에 모두 동의해 주세요."));
		agree(cookie, """
				{"version":0,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14"]}""")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONSENT_OUTDATED"));

		assertThat(consentVersionOf(email)).as("동의 대기 그대로").isZero();
		assertThat(consentRowCount(email)).as("동의 이력").isZero();
		mockMvc.perform(get("/api/v1/pets").cookie(cookie)).andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("#506-S10 막 가입한 회원(0)이 동의하지 않으면 204와 쿠키 삭제를 받고 보관 없이 탈퇴되며, 다음 하드 삭제가 회원·소셜 계정을 지우고 연결 끊기 대상에 남긴다")
	void declineWithdrawsJustJoinedMember() throws Exception {
		String email = newEmail();
		String kakaoId = "kakao-" + UUID.randomUUID();
		Cookie cookie = accessTokenCookie(kakaoLogin(kakaoId, email).andReturn());
		Long memberId = memberIdOf(email);

		decline(cookie).andExpect(status().isNoContent())
			.andExpect(cookie().maxAge(AccessTokenCookie.NAME, 0));

		// 회원 행을 바로 지우지 않고, 보관이 이미 끝난 탈퇴로 둔다 (#532 리뷰)
		assertThat(jdbcTemplate.queryForObject("""
				select status = 'WITHDRAWN' and withdrawn_at <= now() - interval '30 days' from member where id = ?
				""", Boolean.class, memberId)).as("보관 없는 탈퇴").isTrue();
		// 탈퇴로 토큰 세대가 올라가 예전 토큰은 더 쓸 수 없다
		mockMvc.perform(get("/api/v1/members/me").cookie(cookie)).andExpect(status().isUnauthorized());

		hardDelete.deleteExpired();

		assertThat(count("select count(*) from member where id = ?", memberId)).as("회원").isZero();
		assertThat(count("select count(*) from social_account where member_id = ?", memberId)).as("소셜 계정").isZero();
		assertThat(count("select count(*) from social_unlink_retry where provider = 'KAKAO' and provider_user_id = ?",
				kakaoId)).as("연결 끊기 대상").isEqualTo(1);
	}

	@Test
	@DisplayName("#506-S10 동의 기록이 없는 회원(null)이 동의하지 않으면 쿠키만 지워지고 회원은 남으며, JSON이 아닌 요청은 415다")
	void declineKeepsExistingMember() throws Exception {
		String email = newEmail();
		signUpWithoutConsent(email);
		Cookie cookie = accessTokenCookie(login(email).andReturn());

		// 다른 사이트의 폼 요청처럼 Content-Type이 JSON이 아니면 지우지 않고 415다
		mockMvc.perform(post("/api/v1/members/me/consents/decline").cookie(cookie))
			.andExpect(status().isUnsupportedMediaType());

		decline(cookie).andExpect(status().isNoContent())
			.andExpect(cookie().maxAge(AccessTokenCookie.NAME, 0));
		assertThat(count("select count(*) from member where email = ?", email)).as("회원").isEqualTo(1);
		assertThat(consentVersionOf(email)).isNull();
	}

	private org.springframework.test.web.servlet.ResultActions kakaoLogin(String kakaoId, String email)
			throws Exception {
		String code = "code-" + UUID.randomUUID();
		doReturn(new SocialProfile(AuthProvider.KAKAO, kakaoId, email, "보호자"))
			.when(socialProfiles).load(any(), eq(code), any(), any());
		return mockMvc.perform(post("/api/v1/auth/oauth/kakao").contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\",\"redirectUri\":\"http://localhost:3000/auth/callback/kakao\"}".formatted(code)));
	}

	@Test
	@DisplayName("#751-S1 막기가 켜진 뒤 소셜로 처음 가입했거나 동의 없이 이메일로 가입한 회원은 가입 완료가 아니고(PENDING), 처음 필수 동의를 마친 시각에 한 번 완료되며 재동의로 바뀌지 않는다 (#815)")
	void signupCompletesAtFirstRequiredConsent() throws Exception {
		String social = newEmail();
		Cookie socialCookie = accessTokenCookie(kakaoLogin("kakao-" + UUID.randomUUID(), social).andReturn());
		String email = newEmail();
		signUpWithoutConsent(email);
		Cookie emailCookie = accessTokenCookie(login(email).andExpect(status().isOk()).andReturn());

		for (String each : java.util.List.of(social, email)) {
			assertThat(signupCompletionOf(each)).as(each).isEqualTo("PENDING");
			assertThat(signupCompletedAtOf(each)).as(each).isNull();
		}

		agree(socialCookie, REQUIRED).andExpect(status().isNoContent());
		agree(emailCookie, REQUIRED).andExpect(status().isNoContent());

		for (String each : java.util.List.of(social, email)) {
			assertThat(signupCompletionOf(each)).as(each).isEqualTo("COMPLETED");
			assertThat(signupCompletedAtOf(each)).as(each).isEqualTo(firstConsentAtOf(each));
		}
		java.sql.Timestamp completed = signupCompletedAtOf(social);
		agree(socialCookie, REQUIRED).andExpect(status().isNoContent());
		assertThat(signupCompletedAtOf(social)).as("재동의 뒤 가입 완료 시각").isEqualTo(completed);
	}

	// 이 기능 전의 가입 화면처럼 동의 없이 가입한다 (#506-S3)
	private void signUpWithoutConsent(String email) throws Exception {
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s"}
					""".formatted(email, signUpTokens.issue(email))))
			.andExpect(status().isCreated());
	}

	private org.springframework.test.web.servlet.ResultActions login(String email) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"correct-password\"}".formatted(email)));
	}

	private org.springframework.test.web.servlet.ResultActions agree(Cookie cookie, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/members/me/consents").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private org.springframework.test.web.servlet.ResultActions decline(Cookie cookie) throws Exception {
		return mockMvc.perform(post("/api/v1/members/me/consents/decline").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON));
	}

	private static Cookie accessTokenCookie(MvcResult result) {
		Cookie cookie = result.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	private Integer consentVersionOf(String email) {
		return jdbcTemplate.queryForObject("select consent_version from member where email = ?", Integer.class, email);
	}

	private Integer locationConsentVersionOf(String email) {
		return jdbcTemplate.queryForObject("select location_consent_version from member where email = ?", Integer.class,
				email);
	}

	private String signupCompletionOf(String email) {
		return jdbcTemplate.queryForObject("select signup_completion from member where email = ?", String.class, email);
	}

	private java.sql.Timestamp signupCompletedAtOf(String email) {
		return jdbcTemplate.queryForObject("select signup_completed_at from member where email = ?",
				java.sql.Timestamp.class, email);
	}

	private java.sql.Timestamp firstConsentAtOf(String email) {
		return jdbcTemplate.queryForObject("""
				select min(c.agreed_at) from member_consent c join member m on m.id = c.member_id where m.email = ?
				""", java.sql.Timestamp.class, email);
	}

	private Long memberIdOf(String email) {
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private long consentRowCount(String email) {
		return jdbcTemplate.queryForObject("""
				select count(*) from member_consent c join member m on m.id = c.member_id where m.email = ?
				""", Long.class, email);
	}

	private long count(String sql, Object arg) {
		return jdbcTemplate.queryForObject(sql, Long.class, arg);
	}

	// 테스트끼리 같은 DB를 쓰므로 이메일이 겹치지 않게 한다
	private static String newEmail() {
		return "gate-" + UUID.randomUUID() + "@example.com";
	}

}
