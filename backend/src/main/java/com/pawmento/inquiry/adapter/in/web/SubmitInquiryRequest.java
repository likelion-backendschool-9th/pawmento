package com.pawmento.inquiry.adapter.in.web;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;

import tools.jackson.databind.annotation.JsonDeserialize;

// 유형·제목·내용의 규칙은 도메인(InquiryCategory, InquiryText)이 검사한다.
// 1단계는 eraseStoredLocations를 받지 않으므로 모르는 키로 400이다 (#956 작업 순서 1)
@RejectUnknownJsonKeys
record SubmitInquiryRequest(
		@JsonDeserialize(using = StrictJson.class) String category,
		@JsonDeserialize(using = StrictJson.class) String title,
		@JsonDeserialize(using = StrictJson.class) String content) {
}
