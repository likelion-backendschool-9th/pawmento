package com.pawmento.inquiry.adapter.in.web;

import java.time.Instant;

import com.pawmento.inquiry.application.port.in.InquiryRevocationResult;

// 위치 철회 처리 결과 (#956-R6). outcome은 ACCEPTED·ON_HOLD·MEMBER_NOT_FOUND이고, 작업 ID·상태는 전체 철회일 때만 있다.
// status·version은 처리 뒤 문의의 값이다. 화면은 이 version으로 답변을 저장한다
record InquiryRevocationResponse(Long inquiryId, String outcome, Instant processedAt, Long processedBy,
		Long revocationId, String revocationStatus, String status, long version) {

	static InquiryRevocationResponse from(InquiryRevocationResult result) {
		return new InquiryRevocationResponse(result.inquiryId(), result.outcome(), result.processedAt(),
				result.processedBy(), result.revocationId(), result.revocationStatus(), result.status(),
				result.version());
	}
}
