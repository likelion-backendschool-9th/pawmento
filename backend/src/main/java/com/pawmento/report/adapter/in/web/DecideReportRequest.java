package com.pawmento.report.adapter.in.web;

import java.util.List;

import com.pawmento.report.application.port.in.DecideReportCommand;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

// 처리·기각 요청 (#92 처리 요청). 결정과 메모의 규칙은 도메인(ReportDecision)이 본다.
// 문자열은 JSON 문자열만, 버전은 JSON 정수만 받는다(문자열·소수는 400). targetVersion은 빠뜨리면 null과 같다.
// alsoDecide는 함께 처리할 같은 대상의 대기 신고다. 빠뜨리거나 빈 배열이면 한 건만 처리한다 (#1088-R3)
record DecideReportRequest(
		@JsonDeserialize(using = JsonStringOnly.class) String resolution,
		@NotNull(message = VERSION_MESSAGE) @PositiveOrZero(message = VERSION_MESSAGE)
		@JsonDeserialize(using = JsonLongOnly.class) Long version,
		@PositiveOrZero(message = "targetVersion은 0 이상의 정수이거나 null이어야 해요.")
		@JsonDeserialize(using = JsonLongOnly.class) Long targetVersion,
		@JsonDeserialize(using = JsonStringOnly.class) String note,
		List<@NotNull(message = ALSO_DECIDE_MESSAGE) @Valid AlsoDecide> alsoDecide) {

	static final String VERSION_MESSAGE = "version은 0 이상의 정수여야 해요.";
	static final String ALSO_DECIDE_MESSAGE = "alsoDecide의 항목은 1 이상의 reportId와 0 이상의 version이어야 해요.";

	record AlsoDecide(
			@NotNull(message = ALSO_DECIDE_MESSAGE) @Positive(message = ALSO_DECIDE_MESSAGE)
			@JsonDeserialize(using = JsonLongOnly.class) Long reportId,
			@NotNull(message = ALSO_DECIDE_MESSAGE) @PositiveOrZero(message = ALSO_DECIDE_MESSAGE)
			@JsonDeserialize(using = JsonLongOnly.class) Long version) {
	}

	// 50건 초과·중복·이 신고 자신은 서비스가 본다
	DecideReportCommand toCommand(Long reportId, Long processorId) {
		var refs = alsoDecide == null ? List.<DecideReportCommand.ReportRef>of()
				: alsoDecide.stream().map(item -> new DecideReportCommand.ReportRef(item.reportId(), item.version()))
					.toList();
		return new DecideReportCommand(reportId, processorId, resolution, version, targetVersion, note, refs);
	}
}
