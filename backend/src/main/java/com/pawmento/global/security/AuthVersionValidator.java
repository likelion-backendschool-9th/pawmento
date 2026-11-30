package com.pawmento.global.security;

import java.util.OptionalInt;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

// 토큰의 세대(ver)가 회원의 현재 세대(auth_version)와 같을 때만 통과시킨다. 탈퇴하면 세대가 올라가 탈퇴 전 토큰은 거부된다 (#155-S2)
// ver가 없는 토큰은 이 검사 전에 발급된 것이라 세대 1로 본다. 기존 회원은 모두 세대 1이라, 배포해도 로그인이 풀리지 않는다
class AuthVersionValidator implements OAuth2TokenValidator<Jwt> {

	private static final int FIRST_VERSION = 1;

	private static final OAuth2Error STALE_TOKEN = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
			"더 이상 쓸 수 없는 토큰입니다.", null);

	private final AuthVersionReader reader;

	AuthVersionValidator(AuthVersionReader reader) {
		this.reader = reader;
	}

	@Override
	public OAuth2TokenValidatorResult validate(Jwt jwt) {
		Long memberId;
		try {
			memberId = Long.valueOf(jwt.getSubject());
		}
		catch (NumberFormatException e) {
			return OAuth2TokenValidatorResult.failure(STALE_TOKEN);
		}
		OptionalInt current = reader.currentAuthVersion(memberId);
		if (current.isEmpty() || current.getAsInt() != tokenVersion(jwt)) {
			return OAuth2TokenValidatorResult.failure(STALE_TOKEN);
		}
		return OAuth2TokenValidatorResult.success();
	}

	private static int tokenVersion(Jwt jwt) {
		Object ver = jwt.getClaim(JwtClaims.VER);
		return ver instanceof Number number ? number.intValue() : FIRST_VERSION;
	}

}