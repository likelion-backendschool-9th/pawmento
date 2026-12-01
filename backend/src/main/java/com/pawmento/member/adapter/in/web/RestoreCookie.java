package com.pawmento.member.adapter.in.web;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.pawmento.global.web.ApiPaths;

import jakarta.servlet.http.HttpServletRequest;

// 복구 토큰 쿠키 (#155-S8). ACCESS_TOKEN과 같은 보호 설정에, 복구 요청에만 붙도록 경로를 좁힌다
@Component
public class RestoreCookie {

	public static final String NAME = "MEMBER_RESTORE";

	static final String PATH = ApiPaths.V1 + "/auth/restore";

	ResponseCookie issue(String token, Duration validFor, HttpServletRequest request) {
		return ResponseCookie.from(NAME, token)
			.httpOnly(true)
			.sameSite("Lax")
			.secure(request.isSecure())
			.path(PATH)
			.maxAge(validFor)
			.build();
	}

    // 같은 이름·경로로 유효 시간 0을 내려 브라우저에서 지운다
	ResponseCookie expire(HttpServletRequest request) {
		return issue("", Duration.ZERO, request);
	}
}