package com.pawmento.inquiry.application.exception;

import com.pawmento.global.exception.RuleViolationException;

// 위치 철회가 아닌 문의에 철회 처리를 눌렀다. 400 (#956-R6)
public final class InquiryNotLocationWithdrawalException extends RuleViolationException {
	public InquiryNotLocationWithdrawalException() {
		super("위치정보 동의 철회 문의만 철회를 처리할 수 있어요.");
	}
}
