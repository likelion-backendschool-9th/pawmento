package com.pawmento.report.application.port.in;

public interface DecideReportUseCase {

	// 처리한 뒤의 상세와 함께 처리한 같은 대상 신고 수를 돌려준다
	DecideReportResult decide(DecideReportCommand command);

}
