package com.pawmento.report.application.port.in;

public interface GetReportDetailUseCase {

	ReportDetailResult get(Long memberId, Long reportId);

}
