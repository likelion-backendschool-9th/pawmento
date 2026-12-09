package com.pawmento.member.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

// 피드 프로필 규칙 위반. 400 VALIDATION으로 나간다 (#1096)
public class InvalidFeedProfileException extends RuleViolationException {

	public InvalidFeedProfileException(String message) {
		super(message);
	}
}
