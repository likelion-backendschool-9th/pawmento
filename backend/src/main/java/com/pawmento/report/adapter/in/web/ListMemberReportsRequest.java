package com.pawmento.report.adapter.in.web;

import com.pawmento.report.application.port.in.ListMemberReportsQuery;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 회원 관련 신고 조회 (#748-R2). 회원 ID와 커서는 JSON 문자열, size는 JSON 정수만 받는다. 명시적 null은 보내지 않은 것으로 본다.
// 회원 ID를 주소에 두지 않는 이유는 #665와 같다(nginx 오류 로그에 회원 식별자가 남지 않게)
record ListMemberReportsRequest(
		@NotNull(message = MEMBER_MESSAGE) @Pattern(regexp = DECIMAL, message = MEMBER_MESSAGE)
		@JsonDeserialize(using = JsonStringOnly.class) String memberId,
		@Pattern(regexp = DECIMAL, message = CURSOR_MESSAGE) @JsonDeserialize(using = JsonStringOnly.class)
		String cursor,
		@Min(value = 1, message = SIZE_MESSAGE) @Max(value = 50, message = SIZE_MESSAGE)
		@JsonDeserialize(using = JsonLongOnly.class) Long size) {

	static final String DECIMAL = "[1-9][0-9]{0,18}";
	static final String MEMBER_MESSAGE = "회원 ID를 확인해 주세요.";
	static final String CURSOR_MESSAGE = "다음 페이지 위치를 확인해 주세요.";
	static final String SIZE_MESSAGE = "한 번에 1~50건까지 조회할 수 있어요.";
	private static final int DEFAULT_SIZE = 20;

	// 19자리는 정규식을 지나도 Long 최댓값(9223372036854775807)을 넘을 수 있다
	@AssertTrue(message = MEMBER_MESSAGE)
	boolean isMemberIdInRange() {
		return inLongRange(memberId);
	}

	@AssertTrue(message = CURSOR_MESSAGE)
	boolean isCursorInRange() {
		return inLongRange(cursor);
	}

	ListMemberReportsQuery toQuery(Long adminId) {
		return new ListMemberReportsQuery(adminId, Long.valueOf(memberId), size == null ? DEFAULT_SIZE : size.intValue(),
				cursor == null ? null : Long.valueOf(cursor));
	}

	private static boolean inLongRange(String value) {
		if (value == null || value.length() < 19) {
			return true;
		}
		return value.compareTo(String.valueOf(Long.MAX_VALUE)) <= 0;
	}
}
