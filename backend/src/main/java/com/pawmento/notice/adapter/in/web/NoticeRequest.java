package com.pawmento.notice.adapter.in.web;

import static com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException.VERSION;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

// 제목·내용 규칙은 도메인(NoticeText)이 검사한다 (#1065-R1·R2)
final class NoticeRequest {
	private NoticeRequest() {
	}

	@RejectUnknownJsonKeys
	record Write(
			@JsonDeserialize(using = StrictJson.class) String title,
			@JsonDeserialize(using = StrictJson.class) String body) {
	}

	// version은 목록이나 한 건 조회에서 읽은 값이다
	@RejectUnknownJsonKeys
	record Edit(
			@JsonDeserialize(using = StrictJson.class) String title,
			@JsonDeserialize(using = StrictJson.class) String body,
			@NotNull(message = VERSION) @PositiveOrZero(message = VERSION) @JsonDeserialize(using = StrictJson.class)
			Long version) {
	}
}
