package com.pawmento.report.application.port.in;

import java.time.Instant;
import java.util.List;

import com.pawmento.report.application.port.in.ListReportItemResult.ReasonType;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetState;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetType;

// 관리자 상세에 허용된 정보만 담는다. 신고자·작성자는 내부 id까지만 준다.
// 보관본을 정리했으면 snapshot은 null이다. 대상이 없으면(MISSING) targetVersion은 null이다.
// 처리 필드 셋은 처리 전에 null이다
public record ReportDetailResult(
		Long reportId,
		TargetType targetType,
		Long targetId,
		Long reporterId,
		Long authorId,
		ReportStatus status,
		ReasonType reasonType,
		String reasonDetail,
		Instant createdAt,
		Long version,
		boolean snapshotExpired,
		Snapshot snapshot,
		TargetState targetState,
		Long targetVersion,
		Long processedBy,
		Instant processedAt,
		String resolutionNote) {

	// 제목이 없는 대상이면 title이, 글이 아니면 categoryCode가 null이다.
	// imageAssetIds는 신고 당시 글 이미지 id를 신고 당시 순서대로 담고, 없으면 빈 목록이다 (#865-R1)
	public record Snapshot(String title, String body, String categoryCode, Long targetVersion,
			List<Long> imageAssetIds) {
	}

}
