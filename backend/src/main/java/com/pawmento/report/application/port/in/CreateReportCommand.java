package com.pawmento.report.application.port.in;

// targetType·reasonType은 요청 그대로의 문자열이다. 확인은 도메인(TargetType, ReportReason)이 한다
public record CreateReportCommand(Long memberId, String targetType, Long targetId, String reasonType,
		String reasonDetail) {
}
