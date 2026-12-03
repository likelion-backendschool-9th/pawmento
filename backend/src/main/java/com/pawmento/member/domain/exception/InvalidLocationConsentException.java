package com.pawmento.member.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

// 위치정보 동의 요청에 버전이 없다 (400, #506-S14)
public class InvalidLocationConsentException extends RuleViolationException {

	public InvalidLocationConsentException() {
		super("위치정보 이용약관 버전을 보내 주세요.");
	}

}
