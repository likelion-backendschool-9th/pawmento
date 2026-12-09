package com.pawmento.report.application.port.in;

import java.time.Instant;

// 관리자 목록에 허용된 정보만 담는다. 페이지·커서와 상세 정보는 별도 계약이다.
public record ListReportItemResult(
		Long reportId,
		TargetType targetType,
		Long targetId,
		ReportStatus status,
		ReasonType reasonType,
		Instant createdAt,
		String snapshotTitle,
		TargetState targetState,
		boolean snapshotExpired,
		// 같은 대상의 지금 PENDING 수. 이 신고가 대기면 자신을 포함한다 (#1088-R1)
		long targetPendingCount) {
	public enum TargetType {
		POST
	}

	public enum ReasonType {
		SPAM, ABUSE, HARMFUL, MISINFO, PRIVACY, OTHER
	}

	// MISSING은 대상 도메인에서 대상을 찾지 못한 경우다
	public enum TargetState {
		VISIBLE, HIDDEN, DELETED, MISSING
	}
}
