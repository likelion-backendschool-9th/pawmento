package com.pawmento.inquiry.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

public final class InquiryNotFoundException extends ResourceNotFoundException {
	public InquiryNotFoundException() {
		super("문의를 찾을 수 없어요.");
	}
}
