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
		String resolutionNote,
		// 같은 대상의 다른 PENDING 신고, 신고 ID 오름차순 최대 SAME_PENDING_LIMIT건. 넘으면 samePendingMore (#1088-R2)
		List<SamePending> samePending,
		boolean samePendingMore) {

	public static final int SAME_PENDING_LIMIT = 50;

	// 다른 신고의 신고자 ID와 사유 상세는 담지 않는다. mine은 그 신고의 신고자가 조회한 관리자인지만 알린다.
	// sameVersion은 그 신고의 신고 당시 글 버전이 이 신고와 같은지다 (#1088-R2)
	public record SamePending(Long reportId, Long version, ReasonType reasonType, Instant createdAt,
			boolean sameVersion, boolean mine) {
	}

	// 제목이 없는 대상이면 title이, 글이 아니면 categoryCode가 null이다.
	// imageAssetIds는 신고 당시 글 이미지 id를 신고 당시 순서대로 담고, 없으면 빈 목록이다 (#865-R1)
	public record Snapshot(String title, String body, String categoryCode, Long targetVersion,
			List<Long> imageAssetIds) {
	}

}
