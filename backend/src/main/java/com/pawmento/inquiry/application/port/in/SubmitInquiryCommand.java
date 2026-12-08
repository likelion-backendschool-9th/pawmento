package com.pawmento.inquiry.application.port.in;

// eraseStoredLocations는 위치 철회 문의에서만 받는다. 다른 유형에서 오면 400이다 (#956-R6)
public record SubmitInquiryCommand(Long memberId, String category, String title, String content,
		Boolean eraseStoredLocations) {
}
