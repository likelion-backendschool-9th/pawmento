package com.pawmento.report.adapter.in.web;

import java.util.Map;

import com.pawmento.global.web.RawQuery;
import com.pawmento.report.adapter.in.web.exception.InvalidReportListRequestException;
import com.pawmento.report.adapter.in.web.exception.InvalidReportListRequestException.Field;

final class ReportListQueryParameters {
	private static final Map<String, Field> FIELDS =
			Map.of("status", Field.STATUS, "size", Field.SIZE, "cursor", Field.CURSOR);

	private ReportListQueryParameters() {
	}

	static ListReportsRequest parse(String query) {
		var values = RawQuery.parse(query, FIELDS.keySet(),
				(key, problem) -> new InvalidReportListRequestException(FIELDS.get(key)));
		return new ListReportsRequest(values.get("status"), values.get("size"), values.get("cursor"));
	}
}
