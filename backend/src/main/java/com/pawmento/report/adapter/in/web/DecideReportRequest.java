package com.pawmento.report.adapter.in.web;

import com.pawmento.report.application.port.in.DecideReportCommand;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

// 처리·기각 요청 (#92 처리 요청). 결정과 메모의 규칙은 도메인(ReportDecision)이 본다.
// 문자열은 JSON 문자열만, 버전은 JSON 정수만 받는다(문자열·소수는 400). targetVersion은 빠뜨리면 null과 같다
record DecideReportRequest(
		@JsonDeserialize(using = JsonStringOnly.class) String resolution,
		@NotNull(message = VERSION_MESSAGE) @PositiveOrZero(message = VERSION_MESSAGE)
		@JsonDeserialize(using = JsonLongOnly.class) Long version,
		@PositiveOrZero(message = "targetVersion은 0 이상의 정수이거나 null이어야 해요.")
		@JsonDeserialize(using = JsonLongOnly.class) Long targetVersion,
		@JsonDeserialize(using = JsonStringOnly.class) String note) {

	static final String VERSION_MESSAGE = "version은 0 이상의 정수여야 해요.";

	DecideReportCommand toCommand(Long reportId, Long processorId) {
		return new DecideReportCommand(reportId, processorId, resolution, version, targetVersion, note);
	}
}
