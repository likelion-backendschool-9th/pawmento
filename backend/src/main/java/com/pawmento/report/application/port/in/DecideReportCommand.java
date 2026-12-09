package com.pawmento.report.application.port.in;

import java.util.List;

// 신고 한 건의 처리·기각 (#92-R3). processorId는 인증된 회원이고, 결정·메모 규칙은 도메인(ReportDecision)이 본다.
// targetVersion은 관리자가 상세에서 본 대상 버전이다. 대상이 없으면(MISSING) null이고 RESOLVED에서만 쓴다.
// alsoDecide는 같은 결과로 함께 처리할 같은 대상의 대기 신고와 관리자가 본 버전이다. 비어 있으면 한 건만 처리한다 (#1088-R3)
public record DecideReportCommand(Long reportId, Long processorId, String resolution, Long expectedVersion,
		Long targetVersion, String note, List<ReportRef> alsoDecide) {

	public static final int ALSO_DECIDE_LIMIT = 50;

	public DecideReportCommand {
		alsoDecide = alsoDecide == null ? List.of() : List.copyOf(alsoDecide);
	}

	public record ReportRef(Long reportId, Long version) {
	}
}
