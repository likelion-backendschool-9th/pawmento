package com.pawmento.global.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

// 발급 5분이 지난 액세스 토큰을 같은 내용으로 다시 발급한다 (#898).
// 요청이 올 때마다 연장되어, 쓰는 동안에는 로그인이 풀리지 않고 마지막 요청 뒤 55~60분 동안 요청이 없을 때만 끊긴다(슬라이딩 만료).
// 필터가 아니라 빈으로 둔다. 보안 설정만 띄우는 @WebMvcTest에는 이 빈이 없어 SecurityConfig가 연장 필터를 넣지 않는다
@Component
@RequiredArgsConstructor
class AccessTokenRenewer {

	// 연장 기준. 짧을수록 마지막 요청 뒤 로그인이 남는 시간이 유효 시간(1시간)에 가까워진다(55~60분).
	// 쿠키는 이 간격마다 한 번까지만 바뀐다 (#903 리뷰)
	private static final Duration RENEW_AFTER = Duration.ofMinutes(5);

	private final JwtEncoder jwtEncoder;

	private final AuthProperties properties;

	private final AccessTokenCookie accessTokenCookie;

	// 아직 새 토큰이면 빈 값을 돌려준다. 요청마다 쿠키를 바꾸지 않게 한다
	Optional<ResponseCookie> renewIfOld(Jwt jwt, HttpServletRequest request) {
		Instant now = Instant.now();
		if (!isOld(jwt, now) || isAdmin(jwt)) {
			return Optional.empty();
		}
		// 회원 id(sub)·역할(role)·세대(ver)는 그대로 두고 발급 시각과 만료 시각만 새로 정한다.
		// 세대는 이 토큰이 인증을 통과할 때 이미 확인했으므로 회원을 다시 조회하지 않는다
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.claims(values -> values.putAll(jwt.getClaims()))
			.issuedAt(now)
			.expiresAt(now.plus(properties.accessTokenTtl()))
			.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
		return Optional.of(accessTokenCookie.issue(token, request));
	}

	// 발급된 지 연장 기준(5분)이 지났는지 본다. 발급 시각이 없는 토큰은 오래된 것으로 본다
	private boolean isOld(Jwt jwt, Instant now) {
		Instant issuedAt = jwt.getIssuedAt();
		return issuedAt == null || !issuedAt.plus(RENEW_AFTER).isAfter(now);
	}

	// 관리자 토큰은 연장하지 않는다. 관리자 경로는 토큰의 역할로 막아, 역할을 회수해도 이미 받은 토큰은
	// 만료까지(최대 1시간) 쓸 수 있다는 정책이다(docs/admin/report-management.md Q2). 연장하면 이 한도가 사라진다
	private static boolean isAdmin(Jwt jwt) {
		return "ADMIN".equals(jwt.getClaimAsString(JwtClaims.ROLE));
	}
}
