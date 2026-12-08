package com.pawmento.report.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 이미 처리된 신고이거나, 관리자가 읽은 뒤 다른 처리가 먼저 커밋됐다 (#92-S6·S7). 같은 요청의 재전송도 구분하지 않는다
public final class ReportDecisionConflictException extends StateConflictException {

	public ReportDecisionConflictException() {
		super("이미 처리됐거나 다른 관리자가 먼저 바꾼 신고예요. 다시 불러와 주세요.");
	}

}
