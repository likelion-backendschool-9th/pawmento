package com.pawmento.member.application.exception;

import com.pawmento.global.exception.RuleViolationException;

// 탈퇴 전에 다시 넣은 비밀번호나 이메일이 맞지 않다. 400 VALIDATION으로 나간다 (#155-S27)
public class WithdrawalConfirmationFailedException extends RuleViolationException {

	public WithdrawalConfirmationFailedException(String message) {
		super(message);
	}
}