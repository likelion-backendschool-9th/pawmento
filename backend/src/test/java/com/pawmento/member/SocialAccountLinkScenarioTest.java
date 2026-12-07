package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.adapter.in.web.SocialLinkCookie;
import com.pawmento.member.application.exception.SocialLoginFailedException;
import com.pawmento.member.application.port.out.LoadSocialProfilePort;
import com.pawmento.member.application.port.out.SocialProfile;
import com.pawmento.member.application.service.SocialLinkTokens;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 소셜 계정 연결 (#109). 시나리오는 docs/member/social-account-link.md 4절에 있다
@PawmentoSpringTest
@AutoConfigureMockMvc
class SocialAccountLinkScenarioTest {

	private static final String LINK = "/api/v1/members/me/social-accounts/";

	private static final String REDIRECT_URI = "http://localhost:3000/auth/callback/kakao";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private SocialLinkTokens tokens;

	@Autowired
	private LoadSocialProfilePort socialProfiles;

	// 정해 두지 않은 code는 제공자가 거절한다
	@BeforeEach
	void rejectUnknownCodes() {
		doThrow(new SocialLoginFailedException("카카오 로그인에 실패했습니다. 다시 시도해 주세요."))
			.when(socialProfiles).load(any(), any(), any(), any());
	}

	@Test
	@DisplayName("#109-S6 이메일 회원이 카카오 연결을 시작해 받은 state와 쿠키로 연결하면 200과 카카오가 든 목록을 받고, 연결 요청은 지워지며, 그 카카오 계정으로 로그인하면 같은 회원이다")
	void link() throws Exception {
		Long a = signUp();
		Cookie access = login(a);
		String sub = "k-" + UUID.randomUUID();
		Started started = start(access, null, "kakao");

		link(access, started.browser(), "kakao", kakao(sub), started.state()).andExpect(status().isOk())
			.andExpect(jsonPath("$.hasPassword").value(true))
			.andExpect(jsonPath("$.socialAccounts.length()").value(1))
			.andExpect(jsonPath("$.socialAccounts[0].provider").value("KAKAO"));

		assertThat(rows(a)).as("연결 요청은 한 번 쓰고 지운다").isEmpty();
		MvcResult social = mockMvc.perform(post("/api/v1/auth/oauth/kakao").contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\",\"redirectUri\":\"%s\"}".formatted(kakao(sub), REDIRECT_URI)))
			.andExpect(status().isOk())
			.andReturn();
		assertThat(((Number) JsonPath.read(social.getResponse().getContentAsString(), "$.id")).longValue())
			.as("카카오 로그인 회원").isEqualTo(a);
	}

	@Test
	@DisplayName("#109-S7 다른 회원에 연결된 카카오 계정을 연결하면 409이고 목록은 그대로다")
	void linkedToOtherMember() throws Exception {
		Long a = signUp();
		Long b = signUp();
		String sub = "k-" + UUID.randomUUID();
		linkedRow(b, "KAKAO", sub);
		Cookie access = login(a);
		Started started = start(access, null, "kakao");

		link(access, started.browser(), "kakao", kakao(sub), started.state()).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONFLICT"));

		assertThat(linkedProviders(a)).isEmpty();
	}

	@Test
	@DisplayName("#109-S8 이미 카카오 계정이 연결된 회원이 다른 카카오 계정을 연결하면 409다")
	void secondAccountOfSameProvider() throws Exception {
		Long a = signUp();
		linkedRow(a, "KAKAO", "k-" + UUID.randomUUID());
		Cookie access = login(a);
		Started started = start(access, null, "kakao");

		link(access, started.browser(), "kakao", kakao("k-" + UUID.randomUUID()), started.state())
			.andExpect(status().isConflict());

		assertThat(linkedProviders(a)).containsExactly("KAKAO");
	}

	@Test
	@DisplayName("#109-S9 이미 연결된 같은 카카오 계정을 다시 연결하면 200이고 목록에 카카오가 한 번만 있다")
	void relinkSameAccount() throws Exception {
		Long a = signUp();
		String sub = "k-" + UUID.randomUUID();
		linkedRow(a, "KAKAO", sub);
		Cookie access = login(a);
		Started started = start(access, null, "kakao");

		link(access, started.browser(), "kakao", kakao(sub), started.state()).andExpect(status().isOk())
			.andExpect(jsonPath("$.socialAccounts.length()").value(1));
	}

	@Test
	@DisplayName("#109-S11 [동시성] 두 회원이 각자 브라우저에서 같은 카카오 계정을 동시에 연결하면 하나만 200이고 나머지는 409다")
	void concurrentLinkOfSameAccount() throws Exception {
		Long a = signUp();
		Long b = signUp();
		Cookie accessA = login(a);
		Cookie accessB = login(b);
		Started startedA = start(accessA, null, "kakao");
		Started startedB = start(accessB, null, "kakao");
		String code = kakao("k-" + UUID.randomUUID());

		List<Integer> statuses = concurrently(
				() -> link(accessA, startedA.browser(), "kakao", code, startedA.state()).andReturn().getResponse().getStatus(),
				() -> link(accessB, startedB.browser(), "kakao", code, startedB.state()).andReturn().getResponse().getStatus());

		assertThat(statuses).containsExactlyInAnyOrder(200, 409);
		assertThat(linkedProviders(a).size() + linkedProviders(b).size()).isEqualTo(1);
	}

	@Test
	@DisplayName("#109-S17 state가 없거나, 다른 회원·다른 제공자·만료된 연결 요청이거나, 쿠키가 없거나 같은 회원의 다른 브라우저 쿠키면 403이고 제공자를 부르지 않으며 소셜 계정은 그대로다")
	void invalidLinkState() throws Exception {
		Long a = signUp();
		Long b = signUp();
		Cookie access = login(a);
		String code = kakao("k-" + UUID.randomUUID());

		Started mine = start(access, null, "kakao");
		link(access, mine.browser(), "kakao", code, null).andExpect(status().isForbidden());
		link(access, null, "kakao", code, mine.state()).andExpect(status().isForbidden());
		// 같은 회원이 다른 브라우저에서 따로 시작했다
		Started otherBrowser = start(login(a), null, "naver");
		link(access, otherBrowser.browser(), "kakao", code, mine.state()).andExpect(status().isForbidden());
		Started others = start(login(b), null, "kakao");
		link(access, others.browser(), "kakao", code, others.state()).andExpect(status().isForbidden());
		Started google = start(access, null, "google");
		link(access, google.browser(), "kakao", code, google.state()).andExpect(status().isForbidden());
		Started expired = start(access, null, "kakao");
		jdbcTemplate.update("update social_link_state set expires_at = now() - interval '1 second' where state_hash = ?",
				tokens.hash(expired.state()));
		link(access, expired.browser(), "kakao", code, expired.state()).andExpect(status().isForbidden());

		verify(socialProfiles, never()).load(any(), eq(code), any(), any());
		assertThat(linkedProviders(a)).isEmpty();
	}

	@Test
	@DisplayName("#109-S19 [동시성] 같은 브라우저에서 같은 state로 연결 요청 두 개가 동시에 오면 하나만 200이고 다른 하나는 403이며, 제공자는 한 번만 부르고 연결 요청은 남지 않는다")
	void concurrentSameState() throws Exception {
		Long a = signUp();
		Cookie access = login(a);
		Started started = start(access, null, "kakao");
		String code = kakao("k-" + UUID.randomUUID());

		List<Integer> statuses = concurrently(
				() -> link(access, started.browser(), "kakao", code, started.state()).andReturn().getResponse().getStatus(),
				() -> link(access, started.browser(), "kakao", code, started.state()).andReturn().getResponse().getStatus());

		assertThat(statuses).containsExactlyInAnyOrder(200, 403);
		verify(socialProfiles, times(1)).load(any(), eq(code), any(), any());
		assertThat(rows(a)).isEmpty();
	}

	@Test
	@DisplayName("#109-S20 제공자가 code를 거절하면 401이고, 같은 state로 다시 연결하면 403이다. 제공자는 한 번만 불리고 연결 요청은 남지 않으며 SOCIAL_LINK 쿠키는 지우지 않는다")
	void providerRejectedThenSameState() throws Exception {
		Long a = signUp();
		Cookie access = login(a);
		Started started = start(access, null, "kakao");
		String rejected = "rejected-" + UUID.randomUUID();

		MvcResult first = link(access, started.browser(), "kakao", rejected, started.state())
			.andExpect(status().isUnauthorized()).andReturn();
		link(access, started.browser(), "kakao", rejected, started.state()).andExpect(status().isForbidden());

		verify(socialProfiles, times(1)).load(any(), eq(rejected), any(), any());
		assertThat(rows(a)).isEmpty();
		assertThat(first.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).as("쿠키를 지우지 않는다")
			.noneMatch(header -> header.startsWith(SocialLinkCookie.NAME + "="));
	}

	@Test
	@DisplayName("#109-S21 같은 브라우저에서 카카오 연결을 시작한 뒤 네이버를 새로 시작하면 카카오 state는 403이고 제공자를 부르지 않는다. 그 403과 성공 응답은 쿠키를 지우지 않아 네이버 연결은 200이다")
	void restartInSameBrowser() throws Exception {
		Long a = signUp();
		Cookie access = login(a);
		Started kakaoStarted = start(access, null, "kakao");
		Started naverStarted = start(access, kakaoStarted.browser(), "naver");
		String kakaoCode = kakao("k-" + UUID.randomUUID());
		String naverCode = "code-" + UUID.randomUUID();
		doReturn(new SocialProfile(AuthProvider.NAVER, "n-" + UUID.randomUUID(), null, "다윗"))
			.when(socialProfiles).load(any(), eq(naverCode), any(), any());

		MvcResult stale = link(access, naverStarted.browser(), "kakao", kakaoCode, kakaoStarted.state())
			.andExpect(status().isForbidden()).andReturn();
		MvcResult naver = link(access, naverStarted.browser(), "naver", naverCode, naverStarted.state())
			.andExpect(status().isOk()).andReturn();

		verify(socialProfiles, never()).load(any(), eq(kakaoCode), any(), any());
		for (MvcResult result : List.of(stale, naver)) {
			assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).as("쿠키를 지우지 않는다")
				.noneMatch(header -> header.startsWith(SocialLinkCookie.NAME + "="));
		}
		assertThat(linkedProviders(a)).containsExactly("NAVER");
	}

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
	@DisplayName("#109-S10 연결 시작은 로그인하지 않으면 401이고, Content-Type: application/json 없이 부르면 415이며, local이나 모르는 제공자는 400이다. 어느 경우에도 연결 요청이 저장되지 않는다. 해제도 로그인하지 않으면 401, JSON 형식 없이 부르면 415, local이나 모르는 제공자는 400이고 떼지 않는다")
	void linkStateRejected() throws Exception {
		Long memberId = signUp();
		Cookie access = login(memberId);

		mockMvc.perform(post(LINK + "kakao/link-state").contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(post(LINK + "kakao/link-state").cookie(access)).andExpect(status().isUnsupportedMediaType());
		for (String provider : List.of("local", "twitter")) {
			linkState(access, null, provider).andExpect(status().isBadRequest());
		}
		// 해제도 본문 없이 JSON 형식을 요구한다
		linkedRow(memberId, "GOOGLE", "g-" + UUID.randomUUID());
		mockMvc.perform(delete(LINK + "google").cookie(access)).andExpect(status().isUnsupportedMediaType());
		mockMvc.perform(delete(LINK + "google").contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isUnauthorized());
		for (String provider : List.of("local", "twitter")) {
			unlink(access, provider).andExpect(status().isBadRequest());
		}
		assertThat(linkedProviders(memberId)).as("거절 뒤 소셜 계정").containsExactly("GOOGLE");

		assertThat(rows(memberId)).isEmpty();
	}

	private ResultActions linkState(Cookie access, Cookie browser, String provider) throws Exception {
		Cookie[] cookies = browser == null ? new Cookie[] { access } : new Cookie[] { access, browser };
		return mockMvc.perform(post(LINK + provider + "/link-state").cookie(cookies).contentType(MediaType.APPLICATION_JSON));
	}

	@Test
	@DisplayName("#109-S12 비밀번호가 있고 구글이 연결된 회원이 구글을 해제하면 204이고 목록에 구글이 없다. 그 구글 계정으로 로그인하면 처음 소셜 로그인으로 다뤄져 다른 회원이 된다")
	void unlink() throws Exception {
		Long a = signUp();
		String sub = "g-" + UUID.randomUUID();
		linkedRow(a, "GOOGLE", sub);
		Cookie access = login(a);

		unlink(access, "google").andExpect(status().isNoContent());

		assertThat(linkedProviders(a)).isEmpty();
		MvcResult google = socialLogin("google", AuthProvider.GOOGLE, sub).andExpect(status().isOk()).andReturn();
		assertThat(idOf(google)).as("해제한 구글로 로그인한 회원").isNotEqualTo(a);
	}

	@Test
	@DisplayName("#109-S13 구글로만 가입한 회원이 구글을 해제하면 마지막 로그인 방법이라 409이고 구글이 그대로 남는다. 연결되지 않은 제공자를 해제하면 204다")
	void lastLoginMethod() throws Exception {
		MvcResult google = socialLogin("google", AuthProvider.GOOGLE, "g-" + UUID.randomUUID())
			.andExpect(status().isOk()).andReturn();
		Long g = idOf(google);
		Cookie access = accessOf(google);

		unlink(access, "google").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
		unlink(access, "kakao").andExpect(status().isNoContent());

		assertThat(linkedProviders(g)).containsExactly("GOOGLE");
	}

	@Test
	@DisplayName("#109-S14 [동시성] 구글·카카오만 연결된 소셜 회원이 두 계정을 동시에 해제하면 하나만 204이고 다른 하나는 409이며 로그인 방법이 하나 남는다")
	void concurrentUnlink() throws Exception {
		MvcResult google = socialLogin("google", AuthProvider.GOOGLE, "g-" + UUID.randomUUID())
			.andExpect(status().isOk()).andReturn();
		Long g = idOf(google);
		Cookie access = accessOf(google);
		linkedRow(g, "KAKAO", "k-" + UUID.randomUUID());

		List<Integer> statuses = concurrently(
				() -> unlink(access, "google").andReturn().getResponse().getStatus(),
				() -> unlink(access, "kakao").andReturn().getResponse().getStatus());

		assertThat(statuses).containsExactlyInAnyOrder(204, 409);
		assertThat(linkedProviders(g)).hasSize(1);
	}

	@Test
	@DisplayName("#109-S16 구글로만 가입한 회원도 네이버를 연결하면 목록에 구글·네이버가 있고, 구글을 해제하면 네이버만 남으며, 그 네이버로 로그인하면 같은 회원이다")
	void socialOnlyMemberLinksAndUnlinks() throws Exception {
		MvcResult google = socialLogin("google", AuthProvider.GOOGLE, "g-" + UUID.randomUUID())
			.andExpect(status().isOk()).andReturn();
		Long g = idOf(google);
		Cookie access = accessOf(google);
		String naverSub = "n-" + UUID.randomUUID();
		String naverCode = profileCode(AuthProvider.NAVER, naverSub);
		Started started = start(access, null, "naver");

		link(access, started.browser(), "naver", naverCode, started.state()).andExpect(status().isOk())
			.andExpect(jsonPath("$.hasPassword").value(false))
			.andExpect(jsonPath("$.socialAccounts.length()").value(2))
			.andExpect(jsonPath("$.socialAccounts[0].provider").value("GOOGLE"))
			.andExpect(jsonPath("$.socialAccounts[1].provider").value("NAVER"));
		unlink(access, "google").andExpect(status().isNoContent());

		assertThat(linkedProviders(g)).containsExactly("NAVER");
		MvcResult naver = socialLogin("naver", AuthProvider.NAVER, naverSub).andExpect(status().isOk()).andReturn();
		assertThat(idOf(naver)).as("네이버로 로그인한 회원").isEqualTo(g);
	}

	private record Started(String state, Cookie browser) {
	}

	// 연결을 시작하고 state와 이 브라우저의 SOCIAL_LINK 쿠키를 돌려준다
	private Started start(Cookie access, Cookie browser, String provider) throws Exception {
		MvcResult result = linkState(access, browser, provider).andExpect(status().isOk()).andReturn();
		Cookie issued = result.getResponse().getCookie(SocialLinkCookie.NAME);
		assertThat(issued).isNotNull();
		return new Started(JsonPath.read(result.getResponse().getContentAsString(), "$.state"),
				new Cookie(SocialLinkCookie.NAME, issued.getValue()));
	}

	private ResultActions link(Cookie access, Cookie browser, String provider, String code, String state)
			throws Exception {
		Cookie[] cookies = browser == null ? new Cookie[] { access } : new Cookie[] { access, browser };
		String stateJson = state == null ? "null" : "\"" + state + "\"";
		return mockMvc.perform(post(LINK + provider).cookie(cookies).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\",\"state\":%s,\"redirectUri\":\"%s\"}".formatted(code, stateJson,
					REDIRECT_URI)));
	}

	private ResultActions unlink(Cookie access, String provider) throws Exception {
		return mockMvc.perform(delete(LINK + provider).cookie(access).contentType(MediaType.APPLICATION_JSON));
	}

	// 그 제공자 계정으로 소셜 로그인한다. 처음이면 가입된다
	private ResultActions socialLogin(String path, AuthProvider provider, String sub) throws Exception {
		return mockMvc.perform(post("/api/v1/auth/oauth/" + path).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\",\"redirectUri\":\"%s\"}".formatted(profileCode(provider, sub),
					REDIRECT_URI)));
	}

	// code 하나에 제공자 계정 하나를 정해 두고 그 code를 돌려준다. 이메일은 계정마다 다르다
	private String profileCode(AuthProvider provider, String sub) {
		String code = "code-" + sub;
		doReturn(new SocialProfile(provider, sub, sub + "@example.com", "다윗"))
			.when(socialProfiles).load(any(), eq(code), any(), any());
		return code;
	}

	private static Long idOf(MvcResult result) throws Exception {
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static Cookie accessOf(MvcResult result) {
		Cookie cookie = result.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	// code 하나에 카카오 계정 하나를 정해 두고 그 code를 돌려준다. 같은 계정이면 같은 code다
	private String kakao(String sub) {
		String code = "code-" + sub;
		doReturn(new SocialProfile(AuthProvider.KAKAO, sub, null, "다윗"))
			.when(socialProfiles).load(any(), eq(code), any(), any());
		return code;
	}

	private void linkedRow(Long memberId, String provider, String sub) {
		jdbcTemplate.update("""
				insert into social_account (member_id, provider, provider_user_id, linked_at)
				values (?, ?, ?, now())
				""", memberId, provider, sub);
	}

	private List<String> linkedProviders(Long memberId) {
		return jdbcTemplate.queryForList("select provider from social_account where member_id = ? order by id",
				String.class, memberId);
	}

	// 두 요청을 같은 순간에 출발시킨다
	@SafeVarargs
	private List<Integer> concurrently(Callable<Integer>... requests) throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(requests.length);
		CountDownLatch ready = new CountDownLatch(1);
		try {
			List<Future<Integer>> futures = new ArrayList<>();
			for (Callable<Integer> request : requests) {
				futures.add(executor.submit(() -> {
					ready.await();
					return request.call();
				}));
			}
			ready.countDown();
			List<Integer> statuses = new ArrayList<>();
			for (Future<Integer> future : futures) {
				statuses.add(future.get(10, TimeUnit.SECONDS));
			}
			return statuses;
		}
		finally {
			executor.shutdownNow();
		}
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
