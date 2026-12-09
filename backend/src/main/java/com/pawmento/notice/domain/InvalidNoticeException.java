package com.pawmento.notice.domain;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidNoticeException extends RuleViolationException {
	public InvalidNoticeException(String message) {
		super(message);
	}
}
