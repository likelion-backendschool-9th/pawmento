package com.pawmento.report.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmento.report.application.port.in.ListMemberReportsUseCase.Page;
import com.pawmento.report.application.port.in.MemberReportItemResult;

// reportId와 nextCursor는 십진 문자열이다. JavaScript 숫자는 2^53을 넘으면 반올림된다 (#748-R2)
record MemberReportListResponse(
		List<Item> items,
		@JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor) {

	static MemberReportListResponse from(Page page) {
		var items = page.items().stream().map(Item::from).toList();
		String nextCursor = page.nextCursor() == null ? null : page.nextCursor().toString();
		return new MemberReportListResponse(items, nextCursor);
	}

	record Item(
			String reportId,
			String relation,
			String status,
			String reasonType,
			String targetType,
			@JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt,
			@JsonInclude(JsonInclude.Include.ALWAYS) @JsonFormat(shape = JsonFormat.Shape.STRING) Instant processedAt) {

		static Item from(MemberReportItemResult result) {
			return new Item(result.reportId().toString(), result.relation().name(), result.status().name(),
					result.reasonType().name(), result.targetType().name(), result.createdAt(), result.processedAt());
		}
	}
}
