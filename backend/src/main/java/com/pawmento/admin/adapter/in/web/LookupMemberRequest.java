package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.LookupMemberQuery;
import com.pawmento.global.web.StrictJsonOrNull;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 관리자 회원 기본 조회 (#665-R1). 회원 ID 하나, 또는 닉네임과 태그 둘 다 중 한 가지로만 찾는다.
// 세 값 모두 JSON 문자열만 받는다(StrictJson). 숫자 memberId는 400이다. 명시적 null은 보내지 않은 것으로 본다
record LookupMemberRequest(
    @Pattern(regexp = "[1-9][0-9]{0,18}", message = MESSAGE) @JsonDeserialize(using = StrictJsonOrNull.class)
        String memberId,
    @JsonDeserialize(using = StrictJsonOrNull.class) String nickname,
    @Pattern(regexp = "[0-9]{4}", message = MESSAGE) @JsonDeserialize(using = StrictJsonOrNull.class) String tag) {

  static final String MESSAGE = "회원 ID 또는 닉네임과 네 자리 태그 중 한 가지로 조회해 주세요.";

  @AssertTrue(message = MESSAGE)
  boolean isOneWay() {
    return memberId != null ? nickname == null && tag == null : nickname != null && tag != null;
  }

  // 앞뒤 공백을 뺀 닉네임이 비면 안 된다
  @AssertTrue(message = MESSAGE)
  boolean isNicknameNotBlank() {
    return nickname == null || !nickname.isBlank();
  }

  // 19자리는 정규식을 지나도 Long 최댓값(9223372036854775807)을 넘을 수 있다
  @AssertTrue(message = MESSAGE)
  boolean isMemberIdInRange() {
    if (memberId == null || memberId.length() < 19) return true;
    return memberId.compareTo(String.valueOf(Long.MAX_VALUE)) <= 0;
  }

  LookupMemberQuery toQuery(Long adminId) {
    return memberId != null
        ? new LookupMemberQuery(adminId, Long.valueOf(memberId), null, null)
        : new LookupMemberQuery(adminId, null, nickname.strip(), tag);
  }
}
