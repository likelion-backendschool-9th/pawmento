package com.pawmento.inquiry.adapter.in.web;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;

import tools.jackson.databind.annotation.JsonDeserialize;

// 유형·제목·내용의 규칙은 도메인(InquiryCategory, InquiryText)이 검사한다.
// eraseStoredLocations는 위치 철회 문의에서만 받고, 그 유형에서 빠지면 서비스가 400으로 거절한다 (#956-R6)
@RejectUnknownJsonKeys
record SubmitInquiryRequest(
		@JsonDeserialize(using = StrictJson.class) String category,
		@JsonDeserialize(using = StrictJson.class) String title,
		@JsonDeserialize(using = StrictJson.class) String content,
		@JsonDeserialize(using = StrictJson.class) Boolean eraseStoredLocations) {
}
