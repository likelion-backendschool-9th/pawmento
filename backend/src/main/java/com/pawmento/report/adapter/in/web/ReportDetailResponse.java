package com.pawmento.report.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.pawmento.global.web.ApiPaths;
import com.pawmento.report.application.port.in.DecideReportResult;
import com.pawmento.report.application.port.in.ReportDetailResult;

// 처리 전·후 모양이 같다. null인 필드도 키를 빼지 않는다.
// samePending은 같은 대상의 다른 대기 신고다. 신고자 ID와 사유 상세는 싣지 않는다 (#1088-R2).
// alsoDecidedCount는 처리 응답에서만 숫자이고 상세 조회에서는 null이다 (#1088-R3)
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
		String resolutionNote,
		List<SamePending> samePending,
		boolean samePendingMore,
		Integer alsoDecidedCount) {

	record SamePending(Long reportId, Long version, String reasonType,
			@JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt, boolean sameVersion, boolean mine) {
	}

	record Snapshot(String title, String body, String categoryCode, Long targetVersion, List<Image> images) {
	}

	// 커뮤니티 글 첨부(PostResponse.Attachment)와 같은 모양이고, 주소는 이 신고의 관리자 이미지 경로다 (#865-R1)
	record Image(Long assetId, String contentUrl, String thumbnailUrl) {

		static Image of(Long reportId, Long assetId) {
			String path = ApiPaths.V1 + "/admin/reports/" + reportId + "/images/" + assetId;
			return new Image(assetId, path + "/content", path + "/thumbnail");
		}
	}

	static ReportDetailResponse from(DecideReportResult result) {
		return from(result.detail(), result.alsoDecidedCount());
	}

	static ReportDetailResponse from(ReportDetailResult result) {
		return from(result, null);
	}

	private static ReportDetailResponse from(ReportDetailResult result, Integer alsoDecidedCount) {
		var snapshot = result.snapshot() == null ? null
				: new Snapshot(result.snapshot().title(), result.snapshot().body(), result.snapshot().categoryCode(),
						result.snapshot().targetVersion(), result.snapshot().imageAssetIds().stream()
							.map(assetId -> Image.of(result.reportId(), assetId))
							.toList());
		return new ReportDetailResponse(result.reportId(), result.targetType().name(), result.targetId(),
				result.reporterId(), result.authorId(), result.status().name(), result.reasonType().name(),
				result.reasonDetail(), result.createdAt(), result.version(), result.snapshotExpired(), snapshot,
				result.targetState().name(), result.targetVersion(), result.processedBy(), result.processedAt(),
				result.resolutionNote(), result.samePending().stream()
					.map(pending -> new SamePending(pending.reportId(), pending.version(), pending.reasonType().name(),
							pending.createdAt(), pending.sameVersion(), pending.mine()))
					.toList(),
				result.samePendingMore(), alsoDecidedCount);
	}
}
