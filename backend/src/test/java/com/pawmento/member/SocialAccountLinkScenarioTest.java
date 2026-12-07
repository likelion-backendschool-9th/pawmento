package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.adapter.in.web.SocialLinkCookie;
import com.pawmento.member.application.service.SocialLinkTokens;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 소셜 계정 연결 (#109). 시나리오는 docs/member/social-account-link.md 4절에 있다
@PawmentoSpringTest
@AutoConfigureMockMvc
class SocialAccountLinkScenarioTest {

	private static final String LINK = "/api/v1/members/me/social-accounts/";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private SocialLinkTokens tokens;

	@Test
	@DisplayName("#109-S21 연결을 시작하면 state는 본문으로, 브라우저 확인값은 연결 경로에만 붙는 HttpOnly 쿠키로 받고 DB에는 두 값의 해시만 남는다. 같은 브라우저에서 다른 제공자로 다시 시작하면 이전 연결 요청은 지워진다")
	void issueLinkState() throws Exception {
		Long memberId = signUp();
		Cookie access = login(memberId);

		// 경로의 제공자 이름은 대소문자를 가리지 않는다 (#868 리뷰)
		MvcResult kakao = linkState(access, null, "KAKAO").andExpect(status().isOk()).andReturn();
		String kakaoState = JsonPath.read(kakao.getResponse().getContentAsString(), "$.state");
		String setCookie = kakao.getResponse().getHeader(HttpHeaders.SET_COOKIE);
		assertThat(setCookie).startsWith(SocialLinkCookie.NAME + "=")
			.contains("HttpOnly", "SameSite=Lax", "Path=/api/v1/members/me/social-accounts", "Max-Age=600");
		Cookie browser = kakao.getResponse().getCookie(SocialLinkCookie.NAME);
		assertThat(browser).isNotNull();
		assertThat(rows(memberId)).containsExactly(
				List.of("KAKAO", tokens.hash(kakaoState), tokens.hash(browser.getValue())));
		assertThat(jdbcTemplate.queryForObject(
				"select count(*) from social_link_state where state_hash = ? or browser_hash = ?", Long.class,
				kakaoState, browser.getValue())).as("원래 값은 저장하지 않는다").isZero();

		// 같은 브라우저(이전 SOCIAL_LINK 쿠키)에서 네이버로 새로 시작한다
		MvcResult naver = linkState(access, new Cookie(SocialLinkCookie.NAME, browser.getValue()), "naver")
			.andExpect(status().isOk()).andReturn();
		String naverState = JsonPath.read(naver.getResponse().getContentAsString(), "$.state");
		String naverBrowser = naver.getResponse().getCookie(SocialLinkCookie.NAME).getValue();
		assertThat(rows(memberId)).as("이전 연결 요청은 무효").containsExactly(
				List.of("NAVER", tokens.hash(naverState), tokens.hash(naverBrowser)));
	}

	@Test
	@DisplayName("#109-S10 연결 시작은 로그인하지 않으면 401이고, Content-Type: application/json 없이 부르면 415이며, local이나 모르는 제공자는 400이다. 어느 경우에도 연결 요청이 저장되지 않는다")
	void linkStateRejected() throws Exception {
		Long memberId = signUp();
		Cookie access = login(memberId);

		mockMvc.perform(post(LINK + "kakao/link-state").contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(post(LINK + "kakao/link-state").cookie(access)).andExpect(status().isUnsupportedMediaType());
		for (String provider : List.of("local", "twitter")) {
			linkState(access, null, provider).andExpect(status().isBadRequest());
		}

		assertThat(rows(memberId)).isEmpty();
	}

	private ResultActions linkState(Cookie access, Cookie browser, String provider) throws Exception {
		Cookie[] cookies = browser == null ? new Cookie[] { access } : new Cookie[] { access, browser };
		return mockMvc.perform(post(LINK + provider + "/link-state").cookie(cookies).contentType(MediaType.APPLICATION_JSON));
	}

	private List<List<String>> rows(Long memberId) {
		return jdbcTemplate.query(
				"select provider, state_hash, browser_hash from social_link_state where member_id = ? order by id",
				(rs, i) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3)), memberId);
	}

	private String emailOf(Long memberId) {
		return jdbcTemplate.queryForObject("select email from member where id = ?", String.class, memberId);
	}

	private Long signUp() throws Exception {
		String email = "link-" + UUID.randomUUID() + "@example.com";
		MvcResult result = mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s",
					 "consent":{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14"]}}
					""".formatted(email, signUpTokens.issue(email))))
			.andExpect(status().isCreated())
			.andReturn();
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
	}

	private Cookie login(Long memberId) throws Exception {
		MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"correct-password\"}".formatted(emailOf(memberId))))
			.andExpect(status().isOk())
			.andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}
}
