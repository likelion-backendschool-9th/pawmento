package com.pawmento.report.application.port.in;

public interface GetReportSummaryUseCase {

	Summary get(Long memberId);

	record Summary(long pending, long resolved, long dismissed, long unclassified, long total) {
	}

}
