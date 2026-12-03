package com.pawmento.member.application.port.in;

// 로그인한 회원이 지금 버전 약관에 동의한다 (#506-R4)
public interface AgreeConsentUseCase {

	void agree(AgreeConsentCommand command);

}
