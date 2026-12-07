package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.global.security.JwtClaims;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/auth-base.md의 #898에 있다.
// 발급 시각을 정한 토큰은 로그인과 같은 키(JwtEncoder)로 만든다. 새 회원의 세대(ver)는 1이다
@PawmentoSpringTest
@AutoConfigureMockMvc
class SessionRenewalScenarioTest {

	private static final String ME = "/api/v1/members/me";

	private static final String PASSWORD = "correct-password";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JwtEncoder jwtEncoder;

	@Autowired
	private JwtDecoder jwtDecoder;

	@Test
	@DisplayName("#898-S1 발급 30분이 안 된 토큰은 쿠키를 바꾸지 않고, 30분이 지난 토큰은 같은 회원·역할·세대로 1시간짜리 새 쿠키를 받아 그 쿠키로 계속 쓴다")
	void renewsAfterHalfLife() throws Exception {
		long memberId = signUp();

		mockMvc.perform(get(ME).cookie(tokenIssuedAgo(memberId, "USER", Duration.ofMinutes(29))))
			.andExpect(status().isOk())
			.andExpect(cookie().doesNotExist(AccessTokenCookie.NAME));

		Instant before = Instant.now();
		MvcResult renewed = mockMvc.perform(get(ME).cookie(tokenIssuedAgo(memberId, "USER", Duration.ofMinutes(31))))
			.andExpect(status().isOk())
			.andExpect(cookie().httpOnly(AccessTokenCookie.NAME, true))
			.andExpect(cookie().sameSite(AccessTokenCookie.NAME, "Lax"))
			.andExpect(cookie().path(AccessTokenCookie.NAME, "/"))
			.andExpect(cookie().maxAge(AccessTokenCookie.NAME, 3600))
			.andReturn();
		Jwt token = jwtDecoder.decode(renewed.getResponse().getCookie(AccessTokenCookie.NAME).getValue());
		assertThat(token.getSubject()).isEqualTo(String.valueOf(memberId));
		assertThat(token.getClaimAsString(JwtClaims.ROLE)).isEqualTo("USER");
		assertThat(((Number) token.getClaim(JwtClaims.VER)).intValue()).isEqualTo(1);
		// JWT 시각은 초 단위로 저장된다
		assertThat(token.getIssuedAt()).isBetween(before.minusSeconds(1), Instant.now().plusSeconds(1));
		assertThat(token.getExpiresAt()).isEqualTo(token.getIssuedAt().plus(Duration.ofHours(1)));

		// 새 쿠키는 막 발급됐으므로 다시 바꾸지 않는다
		mockMvc.perform(get(ME).cookie(new Cookie(AccessTokenCookie.NAME, token.getTokenValue())))
			.andExpect(status().isOk())
			.andExpect(cookie().doesNotExist(AccessTokenCookie.NAME));
	}

	@Test
	@DisplayName("#898-S2 관리자 토큰은 30분이 지나도 연장하지 않는다. 역할을 회수해도 이미 받은 관리자 토큰은 최대 1시간까지만 쓸 수 있다")
	void doesNotRenewAdminToken() throws Exception {
		long memberId = signUp();

		mockMvc.perform(get(ME).cookie(tokenIssuedAgo(memberId, "ADMIN", Duration.ofMinutes(31))))
			.andExpect(status().isOk())
			.andExpect(cookie().doesNotExist(AccessTokenCookie.NAME));
	}

	@Test
	@DisplayName("#898-S3 탈퇴와 동의 거절은 토큰이 30분 넘게 지났어도 새 쿠키 없이 토큰 쿠키를 지우기만 하고, 탈퇴 전 토큰은 다시 쓸 수 없다")
	void doesNotRenewWhenClearingCookie() throws Exception {
		long withdrawing = signUp();
		Cookie withdrawingToken = tokenIssuedAgo(withdrawing, "USER", Duration.ofMinutes(31));
		MvcResult withdrawn = mockMvc.perform(delete(ME).cookie(withdrawingToken).contentType(MediaType.APPLICATION_JSON)
				.content("{\"memberId\":%d,\"password\":\"%s\"}".formatted(withdrawing, PASSWORD)))
			.andExpect(status().isNoContent())
			.andReturn();
		assertOnlyCleared(withdrawn);
		mockMvc.perform(get(ME).cookie(withdrawingToken)).andExpect(status().isUnauthorized());

		long declining = signUp();
		MvcResult declined = mockMvc.perform(post(ME + "/consents/decline")
				.cookie(tokenIssuedAgo(declining, "USER", Duration.ofMinutes(31)))
				.contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isNoContent())
			.andReturn();
		assertOnlyCleared(declined);
	}

	// 응답의 토큰 쿠키는 지우는 것(Max-Age=0) 하나뿐이다
	private static void assertOnlyCleared(MvcResult result) {
		List<String> tokenCookies = result.getResponse().getHeaders(HttpHeaders.SET_COOKIE).stream()
			.filter(header -> header.startsWith(AccessTokenCookie.NAME + "="))
			.toList();
		assertThat(tokenCookies).hasSize(1);
		assertThat(tokenCookies.get(0)).contains("Max-Age=0");
	}

	// 로그인과 같은 키·유효 시간(1시간)으로, 정한 만큼 전에 발급된 토큰을 만든다
	private Cookie tokenIssuedAgo(long memberId, String role, Duration age) {
		Instant issuedAt = Instant.now().minus(age);
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject(String.valueOf(memberId))
			.issuedAt(issuedAt)
			.expiresAt(issuedAt.plus(Duration.ofHours(1)))
			.claim(JwtClaims.ROLE, role)
			.claim(JwtClaims.VER, 1)
			.build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
		return new Cookie(AccessTokenCookie.NAME, token);
	}

	private long signUp() throws Exception {
		String email = "renewal-" + UUID.randomUUID() + "@example.com";
		MvcResult result = mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"%s","verificationToken":"%s"}
						""".formatted(email, PASSWORD, "연장" + UUID.randomUUID().toString().substring(0, 6),
						signUpTokens.issue(email))))
			.andExpect(status().isCreated())
			.andReturn();
		Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		return id.longValue();
	}

}
