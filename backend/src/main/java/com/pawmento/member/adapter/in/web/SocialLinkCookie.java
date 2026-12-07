package com.pawmento.member.adapter.in.web;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.pawmento.global.web.ApiPaths;

import jakarta.servlet.http.HttpServletRequest;

// 소셜 연결의 브라우저 확인값 쿠키 (#109-R4). ACCESS_TOKEN과 같은 보호 설정에, 연결 요청에만 붙도록 경로를 좁힌다.
// 지우지 않는다. 연결 완료 응답이 지우면 그사이 같은 브라우저에서 새로 시작한 연결의 쿠키까지 지워진다 (#109-S21). 10분 뒤 저절로 만료된다
@Component
public class SocialLinkCookie {

	public static final String NAME = "SOCIAL_LINK";

	static final String PATH = ApiPaths.V1 + "/members/me/social-accounts";

	ResponseCookie issue(String token, Duration validFor, HttpServletRequest request) {
		return ResponseCookie.from(NAME, token)
			.httpOnly(true)
			.sameSite("Lax")
			.secure(request.isSecure())
			.path(PATH)
			.maxAge(validFor)
			.build();
	}
}
