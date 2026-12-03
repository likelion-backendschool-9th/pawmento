package com.pawmento.member.application.port.in;

// 가입·동의 화면이 보여 줄 지금 동의 항목과 버전 (#506-R1)
public interface GetConsentPolicyUseCase {

	ConsentPolicyResult get();

}
