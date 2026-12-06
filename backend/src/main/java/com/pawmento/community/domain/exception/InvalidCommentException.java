package com.pawmento.community.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

public class InvalidCommentException extends RuleViolationException {
	public InvalidCommentException(String message) {
		super(message);
	}
}
