package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.ResendSuspensionNoticeCommand;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 정지 안내 메일 다시 보내기 (#1017-R7). 받는 주소는 member가 가입 이메일로 정한다
record ResendSuspensionNoticeRequest(
    @NotNull(message = SuspendMemberRequest.MEMBER)
        @Pattern(regexp = DecimalIds.PATTERN, message = SuspendMemberRequest.MEMBER)
        @JsonDeserialize(using = StrictJson.class) String memberId,
    @NotNull(message = LiftMemberSuspensionRequest.SUSPENSION)
        @Pattern(regexp = DecimalIds.PATTERN, message = LiftMemberSuspensionRequest.SUSPENSION)
        @JsonDeserialize(using = StrictJson.class) String suspensionId) {

  @AssertTrue(message = SuspendMemberRequest.MEMBER)
  boolean isMemberIdInRange() {
    return DecimalIds.inRange(memberId);
  }

  @AssertTrue(message = LiftMemberSuspensionRequest.SUSPENSION)
  boolean isSuspensionIdInRange() {
    return DecimalIds.inRange(suspensionId);
  }

  ResendSuspensionNoticeCommand toCommand(Long adminId) {
    return new ResendSuspensionNoticeCommand(adminId, Long.valueOf(memberId), Long.valueOf(suspensionId));
  }
}
