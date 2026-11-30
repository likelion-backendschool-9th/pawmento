package com.pawmento.global.security;

// 토큰에 담는 값의 이름. 발급(JwtTokenIssuer)과 검증(SecurityConfig)이 같은 이름을 쓴다
public final class JwtClaims {

	// 회원 역할 (USER, ADMIN). 회원 id는 표준 클레임 sub에 담는다
	public static final String ROLE = "role";

	// 토큰 세대. 회원의 auth_version과 다르면 거부한다. 탈퇴하면 세대가 올라가 탈퇴 전 토큰을 쓸 수 없다 (#155-S2)
	public static final String VER = "ver";

	private JwtClaims() {
	}

}
