package com.pawmento.report.application.port.in;

// 처리한 뒤의 상세와 함께 처리한 같은 대상 신고 수. 한 건만 처리했으면 0이다 (#1088-R3)
public record DecideReportResult(ReportDetailResult detail, int alsoDecidedCount) {
}
