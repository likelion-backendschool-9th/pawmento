package com.pawmento.report.application.port.in;

import java.time.Instant;

import com.pawmento.report.application.port.in.ListReportItemResult.ReasonType;
import com.pawmento.report.application.port.in.ListReportItemResult.TargetType;

// 회원 화면의 관련 신고 한 줄이다 (#748-R2). 사유 상세·스냅샷·처리 메모·처리자·상대 회원 ID는 신고 상세에서만 본다.
// processedAt은 처리 전이면 null이다
public record MemberReportItemResult(
		Long reportId,
		Relation relation,
		ReportStatus status,
		ReasonType reasonType,
		TargetType targetType,
		Instant createdAt,
		Instant processedAt) {

	// 자기 글 신고는 접수에서 막으므로 한 신고에서 관계는 하나다
	public enum Relation {
		REPORTER, TARGET_AUTHOR
	}
}
