package com.pawmento.report.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pawmento.global.web.ApiPaths;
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

	record Snapshot(String title, String body, String categoryCode, Long targetVersion, List<Image> images) {
	}

	// 커뮤니티 글 첨부(PostResponse.Attachment)와 같은 모양이고, 주소는 이 신고의 관리자 이미지 경로다 (#865-R1)
	record Image(Long assetId, String contentUrl, String thumbnailUrl) {

		static Image of(Long reportId, Long assetId) {
			String path = ApiPaths.V1 + "/admin/reports/" + reportId + "/images/" + assetId;
			return new Image(assetId, path + "/content", path + "/thumbnail");
		}
	}

	static ReportDetailResponse from(ReportDetailResult result) {
		var snapshot = result.snapshot() == null ? null
				: new Snapshot(result.snapshot().title(), result.snapshot().body(), result.snapshot().categoryCode(),
						result.snapshot().targetVersion(), result.snapshot().imageAssetIds().stream()
							.map(assetId -> Image.of(result.reportId(), assetId))
							.toList());
		return new ReportDetailResponse(result.reportId(), result.targetType().name(), result.targetId(),
				result.reporterId(), result.authorId(), result.status().name(), result.reasonType().name(),
				result.reasonDetail(), result.createdAt(), result.version(), result.snapshotExpired(), snapshot,
				result.targetState().name(), result.targetVersion(), result.processedBy(), result.processedAt(),
				result.resolutionNote());
	}
}
