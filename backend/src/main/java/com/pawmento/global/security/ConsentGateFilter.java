package com.pawmento.global.security;

import java.io.IOException;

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

// 로그인했지만 지금 버전 약관에 동의하지 않은 회원은 아래 경로 말고는 403 CONSENT_REQUIRED로 막는다 (#506-R3, S5~S8).
// pawmento.member.consent-gate.enabled가 켜졌을 때만 SecurityConfig가 체인에 넣는다.
// @Component로 만들지 않는다. 빈이 되면 Spring Boot가 일반 서블릿 필터로 한 번 더 등록해 모든 요청에 두 번 돈다
class ConsentGateFilter extends OncePerRequestFilter {

	private static final PathPatternRequestMatcher.Builder PATH = PathPatternRequestMatcher.withDefaults();

	// 동의 전에도 쓰는 경로: 내 정보(consentRequired 확인), 동의하기, 동의하지 않음, 탈퇴 (#506-S6).
	// 정책 조회·로그아웃은 공개 경로라 토큰을 읽지 않으므로(로그인 안 된 요청으로 들어옴) 따로 적지 않는다
	private static final RequestMatcher ALLOWED = new OrRequestMatcher(
			PATH.matcher(HttpMethod.GET, ApiPaths.V1 + "/members/me"),
			PATH.matcher(HttpMethod.POST, ApiPaths.V1 + "/members/me/consents"),
			PATH.matcher(HttpMethod.POST, ApiPaths.V1 + "/members/me/consents/decline"),
			PATH.matcher(HttpMethod.DELETE, ApiPaths.V1 + "/members/me"));

	private final ConsentStatusReader reader;

	private final SecurityErrorResponder errorResponder;

	ConsentGateFilter(ConsentStatusReader reader, SecurityErrorResponder errorResponder) {
		this.reader = reader;
		this.errorResponder = errorResponder;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		// 로그인하지 않은 요청(공개 경로)은 막을 대상이 아니다
		if (!(authentication instanceof JwtAuthenticationToken token)) {
			chain.doFilter(request, response);
			return;
		}
		// 동의 전에도 쓰는 경로는 DB를 읽지 않고 보낸다
		if (ALLOWED.matches(request)) {
			chain.doFilter(request, response);
			return;
		}
		Long memberId = Long.valueOf(token.getToken().getSubject());
		if (reader.needsConsent(memberId)) {
			errorResponder.consentRequired(response);
			return;
		}
		chain.doFilter(request, response);
	}

}
