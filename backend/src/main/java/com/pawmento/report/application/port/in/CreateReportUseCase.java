package com.pawmento.report.application.port.in;

public interface CreateReportUseCase {

	// 접수한 신고의 id를 돌려준다
	Long create(CreateReportCommand command);

}
