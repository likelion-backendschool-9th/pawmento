package com.pawmento.report.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public class InvalidReportIdException extends RuleViolationException {

	public InvalidReportIdException() {
		super("reportId는 양의 정수 신고 ID여야 해요.");
	}

}
