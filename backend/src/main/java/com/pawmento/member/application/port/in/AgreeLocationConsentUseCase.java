package com.pawmento.member.application.port.in;

// 로그인한 회원이 위치정보 이용약관에 동의한다 (#506-S14)
public interface AgreeLocationConsentUseCase {

	void agree(AgreeLocationConsentCommand command);

}
