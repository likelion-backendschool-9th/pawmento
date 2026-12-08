package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.exception.DuplicateEmailException;
import com.pawmento.member.application.exception.DuplicateSocialAccountException;
import com.pawmento.member.application.exception.SocialLoginFailedException;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LoadSocialProfilePort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.SocialProfile;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;
import com.pawmento.member.application.service.MemberTagGenerator;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/social-login.md에 있다.
// 제공자(구글·카카오·네이버)만 가짜로 바꾸고 HTTP·보안·DB는 실제로 확인한다. 진짜 구글 호출(S14)은 넣지 않는다
@PawmentoSpringTest
@AutoConfigureMockMvc
class SocialLoginScenarioTest {

	private static final String REDIRECT_URI = "http://localhost:3000/auth/callback/google";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private LoadSocialProfilePort socialProfiles;

	@Autowired
	private LoadMemberPort loadMemberPort;

	@Autowired
	private SaveMemberPort saveMemberPort;

	@Autowired
    private MemberTagGenerator tags;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void rejectUnknownSocialCodes() {
		doThrow(new SocialLoginFailedException("구글 로그인에 실패했습니다. 다시 시도해 주세요."))
			.when(socialProfiles).load(any(), any(), any(), any());
	}

	@Test
	@DisplayName("#40-S1 처음 구글 로그인하면 가입되고, 받은 쿠키로 내 정보를 조회할 수 있다")
	void firstGoogleLogin() throws Exception {
		String email = uniqueEmail();
		String sub = uniqueSub();
		String code = google(sub, email, "다윗");

		MvcResult result = socialLogin("google", code).andExpect(status().isOk())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.nickname").value("다윗"))
			.andExpect(jsonPath("$.tag").value(matchesPattern("\\d{4}")))
			.andExpect(jsonPath("$.role").value("USER"))
			.andExpect(jsonPath("$.accessToken").doesNotExist())
			.andExpect(cookie().httpOnly(AccessTokenCookie.NAME, true))
			.andExpect(cookie().sameSite(AccessTokenCookie.NAME, "Lax"))
			.andReturn();

		mockMvc.perform(get("/api/v1/members/me").cookie(accessTokenCookie(result)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(email));

		Member saved = loadMemberPort.loadByEmail(email).orElseThrow();
		assertThat(loadMemberPort.loadByProvider(AuthProvider.GOOGLE, sub)).map(Member::getId).contains(saved.getId());
		assertThat(saved.getPasswordHash()).isNull();
	}

	@Test
	@DisplayName("#40-S3 같은 구글 계정으로 다시 로그인하면 같은 회원이다")
	void returningGoogleLogin() throws Exception {
		String code = google(uniqueSub(), uniqueEmail(), "다윗");

		Integer firstId = idOf(socialLogin("google", code).andExpect(status().isOk()).andReturn());
		Integer secondId = idOf(socialLogin("google", code).andExpect(status().isOk()).andReturn());

		assertThat(secondId).isEqualTo(firstId);
	}

	@Test
	@DisplayName("#40-S5 #109-S15 이메일로 가입한 회원과 같은 이메일(대소문자만 달라도)의 구글 계정은 409이고, 쿠키를 받지 못하며 소셜 계정도 연결되지 않는다")
	void sameEmailAsLocalIsConflict() throws Exception {
		String email = uniqueEmail();
		signUp(email).andExpect(status().isCreated());

		String sub = uniqueSub();

		// 구글이 대소문자를 다르게 준 같은 이메일도 같은 이메일로 본다
		socialLogin("google", google(sub, email.toUpperCase(Locale.ROOT), "다윗")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"))
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("처음 가입한 방법으로 로그인한 뒤 내 계정 설정에서 소셜 계정을 연결해 주세요")))
			.andExpect(cookie().doesNotExist(AccessTokenCookie.NAME));
		// 거절된 구글 계정은 기존 회원에 연결되지 않는다
		assertThat(loadMemberPort.loadByProvider(AuthProvider.GOOGLE, sub)).isEmpty();
	}

	@Test
	@DisplayName("#40-S6 구글로 가입한 이메일로는 이메일 가입을 할 수 없다")
	void localSignUpWithGoogleEmailIsConflict() throws Exception {
		String email = uniqueEmail();
		socialLogin("google", google(uniqueSub(), email, "다윗")).andExpect(status().isOk());

		signUp(email).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
	}

	@Test
	@DisplayName("#40-S7 제공자가 code를 거절하면 401이고 쿠키를 받지 못한다")
	void rejectedCodeIsUnauthorized() throws Exception {
		socialLogin("google", "unknown-code").andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
			.andExpect(cookie().doesNotExist(AccessTokenCookie.NAME));
	}

	@Test
	@DisplayName("#40-S9 지원하지 않는 제공자와 local, code가 없는 요청은 400이다")
	void invalidLoginRequestIsBadRequest() throws Exception {
		String code = google(uniqueSub(), uniqueEmail(), "다윗");

		for (String provider : new String[] { "facebook", "local" }) {
			assertThatCode(() -> socialLogin(provider, code).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION")))
				.as("로그인 제공자=%s", provider).doesNotThrowAnyException();
		}

		mockMvc.perform(post("/api/v1/auth/oauth/google").contentType(MediaType.APPLICATION_JSON)
				.content("{\"redirectUri\":\"" + REDIRECT_URI + "\"}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));
	}

	@Test
	@DisplayName("#40-S10 소셜 회원은 비밀번호 로그인을 할 수 없고, 더미 비교 문자열로도 401이다")
	void socialMemberCannotUsePasswordLogin() throws Exception {
		String email = uniqueEmail();
		socialLogin("google", google(uniqueSub(), email, "다윗")).andExpect(status().isOk());

		for (String password : new String[] { "wrong-password", "absent-member-password" }) {
			login(email, password).andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
				.andExpect(cookie().doesNotExist(AccessTokenCookie.NAME));
		}
	}

	@Test
	@DisplayName("#701-S3 내 정보는 이메일로 가입한 회원에게 hasPassword true를, 구글로만 가입한 회원에게 false를 준다")
	void memberResponseTellsWhetherPasswordExists() throws Exception {
		String localEmail = uniqueEmail();
		signUp(localEmail).andExpect(status().isCreated());
		MvcResult local = login(localEmail, "correct-password").andExpect(status().isOk())
			.andExpect(jsonPath("$.hasPassword").value(true))
			.andReturn();
		mockMvc.perform(get("/api/v1/members/me").cookie(accessTokenCookie(local)))
			.andExpect(jsonPath("$.hasPassword").value(true));

		MvcResult social = socialLogin("google", google(uniqueSub(), uniqueEmail(), "다윗")).andExpect(status().isOk())
			.andExpect(jsonPath("$.hasPassword").value(false))
			.andReturn();
		mockMvc.perform(get("/api/v1/members/me").cookie(accessTokenCookie(social)))
			.andExpect(jsonPath("$.hasPassword").value(false));
	}

	@Test
	@DisplayName("#109-S5 내 로그인 방법 목록은 비밀번호가 있는지와 연결한 소셜 계정의 제공자·연결 시각을 연결한 순서로 주고, 제공자 사용자 id는 주지 않는다. 구글로만 가입한 회원은 hasPassword가 false다")
	void listSocialAccounts() throws Exception {
		String localEmail = uniqueEmail();
		signUp(localEmail).andExpect(status().isCreated());
		MvcResult local = login(localEmail, "correct-password").andExpect(status().isOk()).andReturn();
		// 연결 API(#109 3단계) 전이라 연결된 상태를 행으로 만든다
		String linkedSub = uniqueSub();
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'GOOGLE', ?, now())
				""", idOf(local), linkedSub);
		// 카카오를 하루 먼저 연결했다. 목록은 저장 순서가 아니라 연결 시각 순서다 (#862 리뷰)
		String kakaoSub = "k-" + UUID.randomUUID();
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, 'KAKAO', ?, now() - interval '1 day')
				""", idOf(local), kakaoSub);
		String localBody = mockMvc.perform(get("/api/v1/members/me/social-accounts").cookie(accessTokenCookie(local)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.hasPassword").value(true))
			.andExpect(jsonPath("$.socialAccounts.length()").value(2))
			.andExpect(jsonPath("$.socialAccounts[0].provider").value("KAKAO"))
			.andExpect(jsonPath("$.socialAccounts[1].provider").value("GOOGLE"))
			.andExpect(jsonPath("$.socialAccounts[1].linkedAt").isNotEmpty())
			.andReturn().getResponse().getContentAsString();
		assertThat(localBody).as("제공자 사용자 id").doesNotContain(linkedSub).doesNotContain(kakaoSub)
			.doesNotContain("providerUserId");

		String socialSub = uniqueSub();
		MvcResult social = socialLogin("google", google(socialSub, uniqueEmail(), "다윗")).andExpect(status().isOk())
			.andReturn();
		String socialBody = mockMvc.perform(get("/api/v1/members/me/social-accounts").cookie(accessTokenCookie(social)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.hasPassword").value(false))
			.andExpect(jsonPath("$.socialAccounts.length()").value(1))
			.andExpect(jsonPath("$.socialAccounts[0].provider").value("GOOGLE"))
			.andReturn().getResponse().getContentAsString();
		assertThat(socialBody).as("제공자 사용자 id").doesNotContain(socialSub);
	}

	@Test
	@DisplayName("#40-S15 #40-S16 DB 제약은 같은 소셜 계정과 같은 이메일을 각각 다른 예외로 알려준다")
	void uniqueConstraintsAreTranslated() {
		String sub = uniqueSub();
		String email = uniqueEmail();
		saveMemberPort.saveSocial(Member.registerSocial(email, "다윗",  tags.next("다윗"), Instant.now()), AuthProvider.GOOGLE, sub);

		assertThatThrownBy(() -> saveMemberPort
			.saveSocial(Member.registerSocial(uniqueEmail(), "다윗",  tags.next("다윗"), Instant.now()), AuthProvider.GOOGLE, sub))
			.isInstanceOf(DuplicateSocialAccountException.class);
		assertThatThrownBy(() -> saveMemberPort
			.saveSocial(Member.registerSocial(email, "다윗",  tags.next("다윗"), Instant.now()), AuthProvider.KAKAO, uniqueSub()))
			.isInstanceOf(DuplicateEmailException.class);
	}

	// code 하나에 구글 프로필 하나를 정해 두고 그 code를 돌려준다
	private String google(String sub, String email, String name) {
		String code = "code-" + UUID.randomUUID();
		doReturn(new SocialProfile(AuthProvider.GOOGLE, sub, email, name))
			.when(socialProfiles).load(any(), eq(code), any(), any());
		return code;
	}

	private ResultActions socialLogin(String provider, String code) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/oauth/" + provider).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\",\"redirectUri\":\"%s\"}".formatted(code, REDIRECT_URI)));
	}

	private ResultActions signUp(String email) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"correct-password\",\"nickname\":\"보호자\",\"verificationToken\":\"%s\"}"
				.formatted(email, signUpTokens.issue(email))));
	}

	private ResultActions login(String email, String password) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)));
	}

	private static Integer idOf(MvcResult result) throws Exception {
		return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.id");
	}

	private static Cookie accessTokenCookie(MvcResult result) {
		Cookie cookie = result.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	// 테스트끼리 같은 DB를 쓰므로 이메일과 sub가 겹치지 않게 한다
	private static String uniqueEmail() {
		return "social-" + UUID.randomUUID() + "@example.com";
	}

	private static String uniqueSub() {
		return "g-" + UUID.randomUUID();
	}

}