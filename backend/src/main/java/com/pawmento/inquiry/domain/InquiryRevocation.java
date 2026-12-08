package com.pawmento.inquiry.domain;

import java.time.Instant;

// 위치 철회 문의의 처리 결과 (#956-R6). 처음 저장한 뒤 바꾸지 않는다.
// ACCEPTED면 처리 시각·처리자는 member가 돌려준 최초 값이고, 전체 철회면 작업 ID·상태가 있다.
// ON_HOLD·MEMBER_NOT_FOUND면 결과를 처음 저장한 관리자와 시각이다
public record InquiryRevocation(InquiryRevocationOutcome outcome, Instant processedAt, Long processedBy,
		Long revocationId, String revocationStatus) {
}
