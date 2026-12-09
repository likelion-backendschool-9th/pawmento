package com.pawmento.notice.adapter.in.web;

import static com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException.VERSION;

import com.pawmento.global.web.RejectUnknownJsonKeys;
import com.pawmento.global.web.StrictJson;
import com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException;

import tools.jackson.databind.JsonNode;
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

	// version은 목록이나 한 건 조회에서 읽은 값이다. StrictJson으로 받으면 null·소수·문자열이 공통 문구로 거절되므로,
	// JSON 값 그대로 받아 #1065-R2의 문구로 거절한다 (PR #1082 리뷰)
	@RejectUnknownJsonKeys
	record Edit(
			@JsonDeserialize(using = StrictJson.class) String title,
			@JsonDeserialize(using = StrictJson.class) String body,
			JsonNode version) {

		long checkedVersion() {
			if (version == null || !version.isIntegralNumber() || !version.canConvertToLong() || version.longValue() < 0)
				throw new InvalidNoticeRequestException(VERSION);
			return version.longValue();
		}
	}
}
