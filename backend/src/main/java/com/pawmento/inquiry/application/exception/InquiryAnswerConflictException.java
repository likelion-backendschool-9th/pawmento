package com.pawmento.inquiry.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 읽은 version이 지금 값과 다르다. 다른 관리자가 먼저 답변을 저장했거나 고쳤다 (#956-R4)
public final class InquiryAnswerConflictException extends StateConflictException {
	public InquiryAnswerConflictException() {
		super("다른 관리자가 먼저 바꿨어요. 최신 문의를 불러와 주세요.");
	}
}
