package com.pawmento.member.application.port.in;

// 관리자가 메일로 받은 위치정보 동의 철회를 처리한다 (#828)
public interface RevokeLocationConsentByOperatorUseCase {

	OperatorLocationRevocationResult revoke(RevokeLocationConsentByOperatorCommand command);
}
