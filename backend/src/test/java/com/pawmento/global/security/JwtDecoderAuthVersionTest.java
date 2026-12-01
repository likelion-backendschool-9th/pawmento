package com.pawmento.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;

// 시나리오는 docs/member/withdrawal.md의 1. 탈퇴 요청(#155-R1)에 있다.
// 기본 검증(만료)이 실패하면 세대 조회를 하지 않는지는 요청으로 구분되지 않아(둘 다 401) 디코더로 확인한다
class JwtDecoderAuthVersionTest {

	private final JwtConfig config = new JwtConfig();
	private final JwtConfig.JwtSigningKey key = new JwtConfig.JwtSigningKey(new SecretKeySpec(
			"test-only-jwt-secret-0123456789-abcdefghij".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
	private final AtomicInteger lookups = new AtomicInteger();
	private final AuthVersionReader reader = memberId -> {
		lookups.incrementAndGet();
		return OptionalInt.of(1);
	};
	private final JwtDecoder decoder = config.jwtDecoder(key, reader);
	private final JwtEncoder encoder = config.jwtEncoder(key);

	@Test
	@DisplayName("#155-S2 만료된 토큰은 세대를 조회하지 않고 거부하고, 유효한 토큰만 세대를 한 번 조회한다")
	void expiredTokenSkipsAuthVersionLookup() {
		String expired = token(Instant.now().minus(Duration.ofHours(2)));
		assertThatThrownBy(() -> decoder.decode(expired)).isInstanceOf(JwtValidationException.class);
		assertThat(lookups).hasValue(0);

		String valid = token(Instant.now());
		assertThat(decoder.decode(valid).getSubject()).isEqualTo("7");
		assertThat(lookups).hasValue(1);
	}

	private String token(Instant issuedAt) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.subject("7")
			.issuedAt(issuedAt)
			.expiresAt(issuedAt.plus(Duration.ofMinutes(30)))
			.claim(JwtClaims.VER, 1)
			.build();
		return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
	}

}
