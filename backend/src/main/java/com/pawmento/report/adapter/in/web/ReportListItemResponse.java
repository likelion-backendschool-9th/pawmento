package com.pawmento.report.adapter.in.web;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pawmento.report.application.port.in.ListReportItemResult;

// targetPendingCount는 같은 대상의 지금 대기 신고 수이고, 이 신고가 대기면 자신을 포함한다 (#1088-R1)
public record ReportListItemResponse(
		Long reportId,
		String targetType,
		Long targetId,
		String status,
		String reasonType,
		@JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt,
		String snapshotTitle,
		String targetState,
		boolean snapshotExpired,
		long targetPendingCount) {

	static ReportListItemResponse from(ListReportItemResult result) {
		return new ReportListItemResponse(result.reportId(), result.targetType().name(), result.targetId(),
				result.status().name(), result.reasonType().name(), result.createdAt(), result.snapshotTitle(),
				result.targetState().name(), result.snapshotExpired(), result.targetPendingCount());
	}
}
