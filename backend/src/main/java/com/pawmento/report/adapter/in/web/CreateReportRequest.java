package com.pawmento.report.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import tools.jackson.databind.annotation.JsonDeserialize;

// 대상 종류, 유형과 기타 설명의 규칙은 도메인(TargetType, ReportReason, Report)이 검사한다.
// 문자열 값은 JSON 문자열만, 대상 id는 JSON 정수만 받는다(다른 형식은 400). 대상 id의 필수·양수는 여기서 검사한다
public record CreateReportRequest(
		@JsonDeserialize(using = JsonStringOnly.class)
		String targetType,

		@NotNull(message = "신고 대상을 선택해 주세요.")
		@Positive(message = "신고 대상을 선택해 주세요.")
		@JsonDeserialize(using = JsonLongOnly.class)
		Long targetId,

		@JsonDeserialize(using = JsonStringOnly.class)
		String reasonType,

		@JsonDeserialize(using = JsonStringOnly.class)
		String reasonDetail) {
}
