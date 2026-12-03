package com.pawmento.member.application.port.in;

import com.pawmento.member.domain.Member;

// consentRequired: 지금 버전 약관에 동의하지 않아 동의 화면을 거쳐야 한다 (#506-S5)
public record MemberResult(Long id, String email, String nickname, String tag, String role,
		boolean consentRequired) {

	// 다른 도메인 테스트가 회원 정보만 꾸며 쓰는 생성자. 동의 여부는 보지 않으므로 false다
	public MemberResult(Long id, String email, String nickname, String tag, String role) {
		this(id, email, nickname, tag, role, false);
	}

	public static MemberResult from(Member member) {
		return new MemberResult(member.getId(), member.getEmail(), member.getNickname(), member.getTag(),
				member.getRole().name(), member.needsConsent());
	}
}
