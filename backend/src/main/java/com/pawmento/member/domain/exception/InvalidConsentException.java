package com.pawmento.member.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

// 필수 동의가 빠졌거나 동의를 보내지 않았다. 400 VALIDATION으로 나간다 (#506-S3)
public class InvalidConsentException extends RuleViolationException {

	public InvalidConsentException() {
		super("필수 약관에 모두 동의해 주세요.");
	}

}
