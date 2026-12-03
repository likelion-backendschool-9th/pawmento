package com.pawmento.member.application.port.in;

// 로그인한 회원이 위치정보 이용약관 동의를 철회한다 (#506-S16)
public interface RevokeLocationConsentUseCase {

	void revoke(Long memberId);

}
