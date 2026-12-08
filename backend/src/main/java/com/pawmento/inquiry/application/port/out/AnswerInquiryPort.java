package com.pawmento.inquiry.application.port.out;

import java.time.Instant;

// id와 기대 version이 맞을 때만 답변·답변자·시각을 쓰고 상태를 ANSWERED로, version을 1 올린다. 바꿨으면 true
public interface AnswerInquiryPort {
	boolean answer(Long inquiryId, long expectedVersion, String answer, Long answeredBy, Instant answeredAt);
}
