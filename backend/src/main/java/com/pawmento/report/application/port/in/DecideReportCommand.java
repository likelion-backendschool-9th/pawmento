package com.pawmento.report.application.port.in;

// 신고 한 건의 처리·기각 (#92-R3). processorId는 인증된 회원이고, 결정·메모 규칙은 도메인(ReportDecision)이 본다.
// targetVersion은 관리자가 상세에서 본 대상 버전이다. 대상이 없으면(MISSING) null이고 RESOLVED에서만 쓴다
public record DecideReportCommand(Long reportId, Long processorId, String resolution, Long expectedVersion,
		Long targetVersion, String note) {
}
