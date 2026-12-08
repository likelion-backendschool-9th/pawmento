package com.pawmento.inquiry.application.port.in;

import java.time.Instant;

import com.pawmento.inquiry.domain.Inquiry;

// 회원이 보는 내 문의. 답변한 관리자와 version은 주지 않는다 (#956-R2)
public record MyInquiryResult(Long inquiryId, String category, String title, String content, String status,
		String answer, Instant answeredAt, Instant createdAt) {

	public static MyInquiryResult from(Inquiry inquiry) {
		return new MyInquiryResult(inquiry.id(), inquiry.category().name(), inquiry.title(), inquiry.content(),
				inquiry.status().name(), inquiry.answer(), inquiry.answeredAt(), inquiry.createdAt());
	}
}
