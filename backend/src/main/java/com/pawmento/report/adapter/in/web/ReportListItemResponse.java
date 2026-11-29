package com.pawmento.report.adapter.in.web;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pawmento.report.application.port.in.ListReportItemResult;

// HTTP 경로를 추가하지 않는다. 실제 조회 연결 시 사용할 목록 항목 매핑이다.
public record ReportListItemResponse(
		Long reportId,
		String targetType,
		Long targetId,
		String status,
		String reasonType,
		@JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt,
		String snapshotTitle,
		String targetState,
		boolean snapshotExpired) {

	static ReportListItemResponse from(ListReportItemResult result) {
		return new ReportListItemResponse(result.reportId(), result.targetType().name(), result.targetId(),
				result.status().name(), result.reasonType().name(), result.createdAt(), result.snapshotTitle(),
				result.targetState().name(), result.snapshotExpired());
	}
}
