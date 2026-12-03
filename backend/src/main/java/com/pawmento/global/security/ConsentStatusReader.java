package com.pawmento.global.security;

// 동의 전 막기 필터가 회원이 지금 버전 약관에 동의했는지 묻는다. 회원 저장소를 아는 member가 구현한다 (#506-R3)
public interface ConsentStatusReader {

	// 없는 회원이면 false다. 없는 회원은 토큰 세대 확인(AuthVersionValidator)에서 이미 401로 끝난다
	boolean needsConsent(Long memberId);

}
