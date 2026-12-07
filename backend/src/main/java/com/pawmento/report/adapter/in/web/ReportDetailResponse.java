package com.pawmento.report.adapter.in.web;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pawmento.report.application.port.in.ReportDetailResult;

// 처리 전·후 모양이 같다. null인 필드도 키를 빼지 않는다
public record ReportDetailResponse(
		Long reportId,
		String targetType,
		Long targetId,
		Long reporterId,
		Long authorId,
		String status,
		String reasonType,
		String reasonDetail,
		@JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt,
		Long version,
		boolean snapshotExpired,
		Snapshot snapshot,
		String targetState,
		Long targetVersion,
		Long processedBy,
		@JsonFormat(shape = JsonFormat.Shape.STRING) Instant processedAt,
		String resolutionNote) {

	record Snapshot(String title, String body, String categoryCode, Long targetVersion) {
	}

	static ReportDetailResponse from(ReportDetailResult result) {
		var snapshot = result.snapshot() == null ? null
				: new Snapshot(result.snapshot().title(), result.snapshot().body(), result.snapshot().categoryCode(),
						result.snapshot().targetVersion());
		return new ReportDetailResponse(result.reportId(), result.targetType().name(), result.targetId(),
				result.reporterId(), result.authorId(), result.status().name(), result.reasonType().name(),
				result.reasonDetail(), result.createdAt(), result.version(), result.snapshotExpired(), snapshot,
				result.targetState().name(), result.targetVersion(), result.processedBy(), result.processedAt(),
				result.resolutionNote());
	}
}
