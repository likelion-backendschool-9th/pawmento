package com.pawmento.report.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public class InvalidReportImageIdException extends RuleViolationException {

	public InvalidReportImageIdException() {
		super("assetId는 양의 정수 이미지 ID여야 해요.");
	}

}
