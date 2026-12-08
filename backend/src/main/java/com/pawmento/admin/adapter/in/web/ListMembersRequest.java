package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.ListMembersQuery;
import com.pawmento.global.web.StrictJsonOrNull;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 관리자 전체 회원 목록 (#748-R4). cursor는 JSON 문자열, size는 JSON 정수만 받는다(StrictJson). 둘 다 생략할 수 있고
// 명시적 null은 보내지 않은 것으로 본다. 커서가 회원 ID라 주소에 두지 않는 이유는 #665와 같다(nginx 오류 로그에 회원 식별자가 남지 않게)
record ListMembersRequest(
    @Pattern(regexp = "[1-9][0-9]{0,18}", message = CURSOR_MESSAGE) @JsonDeserialize(using = StrictJsonOrNull.class)
        String cursor,
    @Min(value = 1, message = SIZE_MESSAGE) @Max(value = 50, message = SIZE_MESSAGE)
        @JsonDeserialize(using = StrictJsonOrNull.class) Long size) {

  static final String CURSOR_MESSAGE = "다음 페이지 위치를 확인해 주세요.";
  static final String SIZE_MESSAGE = "한 번에 1~50명까지 조회할 수 있어요.";
  private static final int DEFAULT_SIZE = 20;

  // 19자리는 정규식을 지나도 Long 최댓값(9223372036854775807)을 넘을 수 있다
  @AssertTrue(message = CURSOR_MESSAGE)
  boolean isCursorInRange() {
    if (cursor == null || cursor.length() < 19) return true;
    return cursor.compareTo(String.valueOf(Long.MAX_VALUE)) <= 0;
  }

  ListMembersQuery toQuery(Long adminId) {
    return new ListMembersQuery(adminId, cursor == null ? null : Long.valueOf(cursor),
        size == null ? DEFAULT_SIZE : size.intValue());
  }
}
