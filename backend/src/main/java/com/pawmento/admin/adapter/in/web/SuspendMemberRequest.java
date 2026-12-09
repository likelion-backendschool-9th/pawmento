package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.SuspendMemberCommand;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 관리자 회원 정지 (#1017-R1). memberId는 JSON 문자열, days는 JSON 정수만 받는다(StrictJson). 셋 다 필요하다.
// 사유는 회원에게 그대로 보이는 문구다. 앞뒤 공백은 member가 지우고 저장한다
record SuspendMemberRequest(
    @NotNull(message = MEMBER) @Pattern(regexp = DecimalIds.PATTERN, message = MEMBER)
        @JsonDeserialize(using = StrictJson.class) String memberId,
    @NotNull(message = DAYS) @Min(value = 1, message = DAYS) @Max(value = 365, message = DAYS)
        @JsonDeserialize(using = StrictJson.class) Long days,
    @NotNull(message = REASON) @JsonDeserialize(using = StrictJson.class) String reason) {

  static final String MEMBER = "회원 ID를 확인해 주세요.";
  static final String DAYS = "정지 기간은 1~365일로 정해 주세요.";
  static final String REASON = "정지 사유는 1~500자로 입력해 주세요.";

  @AssertTrue(message = MEMBER)
  boolean isMemberIdInRange() {
    return DecimalIds.inRange(memberId);
  }

  @AssertTrue(message = REASON)
  boolean isReasonLength() {
    return DecimalIds.reasonLength(reason);
  }

  SuspendMemberCommand toCommand(Long adminId) {
    return new SuspendMemberCommand(adminId, Long.valueOf(memberId), days.intValue(), reason);
  }
}
