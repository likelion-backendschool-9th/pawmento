package com.pawmento.inquiry.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidInquiryRequestException extends RuleViolationException {
	public static final String PAGE = "page는 0 이상 107374182 이하의 정수여야 해요.";
	public static final String STATUS = "status는 WAITING, ANSWERED, CLOSED 중 하나여야 해요.";
	public static final String INQUIRY_ID = "inquiryId는 양의 정수 문의 ID여야 해요.";
	public static final String VERSION = "version은 0 이상의 정수여야 해요.";

	public InvalidInquiryRequestException(String message) {
		super(message);
	}
}
