package com.pawmento.inquiry.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 회원이 탈퇴해 답변 없이 종료된 문의에는 답하지 않는다. 409 INQUIRY_CLOSED (#956-R6)
public final class InquiryClosedException extends StateConflictException {
	public InquiryClosedException() {
		super("회원이 탈퇴해 답변 없이 종료된 문의예요.");
	}
}
