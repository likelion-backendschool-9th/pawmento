package com.pawmento.member.adapter.in.web;

import com.pawmento.member.application.port.in.OperatorLocationRevocationResult;

// revocationId·revocationStatus는 저장 위치 삭제까지 요청했을 때만 있다 (#828)
record OperatorLocationRevocationResponse(Long memberId, Long revocationId, String revocationStatus) {

	static OperatorLocationRevocationResponse from(OperatorLocationRevocationResult result) {
		return new OperatorLocationRevocationResponse(result.memberId(), result.revocationId(),
				result.revocationStatus() == null ? null : result.revocationStatus().name());
	}
}
