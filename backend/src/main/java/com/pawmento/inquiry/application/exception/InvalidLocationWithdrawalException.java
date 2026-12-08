package com.pawmento.inquiry.application.exception;

import com.pawmento.global.exception.RuleViolationException;

// 위치 철회 문의의 저장 위치 삭제 여부가 없거나, 다른 유형에 그 값이 왔다. 400 (#956-R6)
public final class InvalidLocationWithdrawalException extends RuleViolationException {
	public static final String MISSING = "저장된 위치도 지울지 골라 주세요.";
	public static final String NOT_ALLOWED = "저장된 위치 삭제는 위치정보 동의 철회 문의에서만 고를 수 있어요.";

	public InvalidLocationWithdrawalException(String message) {
		super(message);
	}
}
