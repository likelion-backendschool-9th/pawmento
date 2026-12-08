package com.pawmento.inquiry.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.pawmento.inquiry.application.port.in.InquiryPage;
import com.pawmento.inquiry.application.port.in.MyInquiryResult;

record MyInquiryResponse(Long inquiryId, String category, String title, String content, String status, String answer,
		Instant answeredAt, Instant createdAt) {

	static MyInquiryResponse from(MyInquiryResult result) {
		return new MyInquiryResponse(result.inquiryId(), result.category(), result.title(), result.content(),
				result.status(), result.answer(), result.answeredAt(), result.createdAt());
	}

	record Page(List<MyInquiryResponse> items, int page, int size, long totalElements, long totalPages) {
		static Page from(InquiryPage<MyInquiryResult> result) {
			return new Page(result.items().stream().map(MyInquiryResponse::from).toList(), result.page(),
					result.size(), result.totalElements(), result.totalPages());
		}
	}
}
