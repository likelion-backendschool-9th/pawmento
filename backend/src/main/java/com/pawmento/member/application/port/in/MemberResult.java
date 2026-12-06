package com.pawmento.member.application.port.in;

import com.pawmento.member.domain.Member;

// consentRequired: 지금 버전 약관에 동의하지 않아 동의 화면을 거쳐야 한다 (#506-S5)
// locationConsentRequired: 지금 버전 위치정보 이용약관에 동의하지 않아 위치 기능 전에 동의 시트를 띄워야 한다 (#506-S13)
// hasPassword: 비밀번호가 있다. 탈퇴 창이 비밀번호와 가입 이메일 중 어느 칸으로 본인을 확인할지 고른다 (#701-S3, #155-S27)
public record MemberResult(Long id, String email, String nickname, String tag, String role,
		boolean consentRequired, boolean locationConsentRequired, boolean hasPassword) {

	// 다른 도메인 테스트가 회원 정보만 꾸며 쓰는 생성자. 동의 여부와 비밀번호 유무는 보지 않으므로 false다
	public MemberResult(Long id, String email, String nickname, String tag, String role) {
		this(id, email, nickname, tag, role, false, false, false);
	}

	public static MemberResult from(Member member) {
		return new MemberResult(member.getId(), member.getEmail(), member.getNickname(), member.getTag(),
				member.getRole().name(), member.needsConsent(), member.needsLocationConsent(), member.hasPassword());
	}

}
