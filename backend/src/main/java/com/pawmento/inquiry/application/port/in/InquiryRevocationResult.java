package com.pawmento.inquiry.application.port.in;

import java.time.Instant;

import com.pawmento.inquiry.domain.Inquiry;

// 위치 철회 처리 결과와 처리 뒤 문의 상태·version (#956-R6). 작업 ID·상태는 전체 철회일 때만 있다
public record InquiryRevocationResult(Long inquiryId, String outcome, Instant processedAt, Long processedBy,
		Long revocationId, String revocationStatus, String status, long version) {

	public static InquiryRevocationResult of(Inquiry inquiry) {
		var revocation = inquiry.revocation();
		return new InquiryRevocationResult(inquiry.id(), revocation.outcome().name(), revocation.processedAt(),
				revocation.processedBy(), revocation.revocationId(), revocation.revocationStatus(),
				inquiry.status().name(), inquiry.version());
	}
}
