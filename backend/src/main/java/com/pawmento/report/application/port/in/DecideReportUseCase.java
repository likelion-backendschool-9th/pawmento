package com.pawmento.report.application.port.in;

public interface DecideReportUseCase {

	// 처리한 뒤의 상세를 돌려준다
	ReportDetailResult decide(DecideReportCommand command);

}
