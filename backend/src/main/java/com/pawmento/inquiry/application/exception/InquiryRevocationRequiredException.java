package com.pawmento.inquiry.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 위치 철회 문의는 철회 처리 결과가 있어야 답할 수 있다. 409 INQUIRY_REVOCATION_REQUIRED (#956-R4)
public final class InquiryRevocationRequiredException extends StateConflictException {
	public InquiryRevocationRequiredException() {
		super("위치정보 동의 철회를 먼저 처리한 뒤 답해 주세요.");
	}
}
