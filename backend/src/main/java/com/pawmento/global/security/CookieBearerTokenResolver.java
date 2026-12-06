package com.pawmento.global.security;

import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.web.util.WebUtils;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

// Authorization 헤더 대신 쿠키에서 액세스 토큰을 읽는다
class CookieBearerTokenResolver implements BearerTokenResolver {

	@Override
	public String resolve(HttpServletRequest request) {
		// 인증 경로와 공개 약관 조회가 만료된 쿠키 때문에 401로 끝나지 않게 한다.
		if (PublicEndpoints.AUTH.matches(request) || PublicEndpoints.PUBLIC_READ.matches(request)) {
			return null;
		}
		Cookie cookie = WebUtils.getCookie(request, AccessTokenCookie.NAME);
		if (cookie == null || cookie.getValue().isBlank()) {
			return null;
		}
		return cookie.getValue();
	}

}
