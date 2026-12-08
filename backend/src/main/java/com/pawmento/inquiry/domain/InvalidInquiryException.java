package com.pawmento.inquiry.domain;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidInquiryException extends RuleViolationException {
	public InvalidInquiryException(String message) {
		super(message);
	}
}
