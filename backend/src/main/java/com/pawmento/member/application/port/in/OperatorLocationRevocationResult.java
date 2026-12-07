package com.pawmento.member.application.port.in;

import com.pawmento.member.domain.LocationRevocationStatus;

// revocationId·revocationStatus는 저장 위치 삭제까지 요청해 전체 철회 작업을 만들었을 때만 있다 (#828)
public record OperatorLocationRevocationResult(Long memberId, Long revocationId,
		LocationRevocationStatus revocationStatus) {

	public static OperatorLocationRevocationResult consentOnly(Long memberId) {
		return new OperatorLocationRevocationResult(memberId, null, null);
	}
}
