package com.pawmento.inquiry.adapter.in.web;

import static com.pawmento.inquiry.adapter.in.web.exception.InvalidInquiryRequestException.VERSION;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

// 답변 본문 규칙은 도메인(InquiryText)이 검사한다. version은 상세에서 읽은 값이다 (#956-R4)
@RejectUnknownJsonKeys
record AnswerInquiryRequest(
		@JsonDeserialize(using = StrictJson.class) String answer,
		@NotNull(message = VERSION) @PositiveOrZero(message = VERSION) @JsonDeserialize(using = StrictJson.class)
		Long version) {
}
