package com.pawmento.member.application.port.in;

// 로그인한 회원이 위치정보 이용약관 동의를 철회한다 (#506-S16)
public interface RevokeLocationConsentUseCase {

	void revoke(Long memberId);

	// 전체 철회를 받아들이고 파기 작업을 남긴다. 파기 실행은 #775의 처리기가 맡는다 (#597, #774)
	RevokeAllLocationConsentResult revokeAll(RevokeAllLocationConsentCommand command);

}
