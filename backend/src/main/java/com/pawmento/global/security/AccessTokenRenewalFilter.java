package com.pawmento.global.security;

import java.io.IOException;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import com.pawmento.global.web.ApiPaths;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

// 로그인한 요청마다 토큰이 오래됐는지 보고, 오래됐으면 새 토큰 쿠키를 응답에 붙인다 (#898).
// @Component로 만들지 않는다. 빈이 되면 Spring Boot가 일반 서블릿 필터로 한 번 더 등록해 모든 요청에 두 번 돈다
@RequiredArgsConstructor
class AccessTokenRenewalFilter extends OncePerRequestFilter {

	private static final PathPatternRequestMatcher.Builder PATH = PathPatternRequestMatcher.withDefaults();

	// 응답에서 토큰 쿠키를 지우는 요청(탈퇴, 동의 거절). 새 쿠키를 같이 내리면 지운 로그인이 되살아날 수 있어 연장하지 않는다
	private static final RequestMatcher CLEARS_COOKIE = new OrRequestMatcher(
			PATH.matcher(HttpMethod.DELETE, ApiPaths.V1 + "/members/me"),
			PATH.matcher(HttpMethod.POST, ApiPaths.V1 + "/members/me/consents/decline"));

	private final AccessTokenRenewer renewer;

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		// 로그인하지 않은 요청(공개 경로)은 연장할 토큰이 없다
		if (authentication instanceof JwtAuthenticationToken token && !CLEARS_COOKIE.matches(request)) {
			// 응답 본문을 쓰기 전에 헤더를 붙여야 하므로 다음 단계로 넘기기 전에 붙인다
			renewer.renewIfOld(token.getToken(), request)
				.ifPresent(cookie -> response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString()));
		}
		chain.doFilter(request, response);
	}

}
