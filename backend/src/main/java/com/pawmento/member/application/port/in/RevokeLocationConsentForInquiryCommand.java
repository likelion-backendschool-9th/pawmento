package com.pawmento.member.application.port.in;

import java.util.UUID;

// operatorId: 처리하는 관리자. expectedRevision: 문의를 접수할 때의 위치 동의 세대.
// requestId: 문의마다 한 번 정해 바꾸지 않는 요청 ID. 재시도와 동시 처리를 하나로 묶는다 (#956-R6)
public record RevokeLocationConsentForInquiryCommand(Long operatorId, Long memberId, boolean eraseStoredLocations,
		UUID requestId, long expectedRevision) {

	public RevokeLocationConsentForInquiryCommand {
		if (memberId == null || requestId == null) {
			throw new IllegalArgumentException("회원 ID와 요청 ID가 필요합니다.");
		}
	}
}
