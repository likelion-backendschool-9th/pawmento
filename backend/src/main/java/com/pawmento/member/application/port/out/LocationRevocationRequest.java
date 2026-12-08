package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.UUID;

// 문의 철회의 요청 ID별 결과 기록 (#956-R6). revocationId는 전체 철회 작업에 연결했을 때만 있다.
// processedBy·processedAt은 그 요청 ID를 처음 받아들인 관리자와 시각이다
public record LocationRevocationRequest(UUID requestId, Long memberId, Long revocationId, Long processedBy,
		Instant processedAt) {
}
