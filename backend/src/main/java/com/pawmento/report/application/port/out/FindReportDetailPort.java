package com.pawmento.report.application.port.out;

import java.time.Instant;
import java.util.Optional;

// 관리자 상세에 쓰는 신고 한 건. 대상의 현재 상태·버전은 FindTargetStatesPort가 붙인다
public interface FindReportDetailPort {

	Optional<Detail> find(Long reportId);

	// 보관본을 정리했으면(snapshotExpired) 제목·본문은 null이다. 처리 전이면 처리 필드 셋이 null이다
	record Detail(Long reportId, String targetType, Long targetId, Long targetAuthorId, Long reporterId,
			String status, String reasonType, String reasonDetail, Instant createdAt, Long version,
			String snapshotTitle, String snapshotBody, String snapshotCategoryCode, Long snapshotTargetVersion,
			boolean snapshotExpired, Long processedBy, Instant processedAt, String resolutionNote) {
	}

}
