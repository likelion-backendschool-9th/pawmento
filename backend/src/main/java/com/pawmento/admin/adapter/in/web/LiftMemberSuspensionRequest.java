package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.LiftMemberSuspensionCommand;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 정지 해제 (#1017-R2). 지금 보고 있는 정지(suspensionId)만 해제한다. 해제 사유는 관리자만 본다
record LiftMemberSuspensionRequest(
    @NotNull(message = SuspendMemberRequest.MEMBER)
        @Pattern(regexp = DecimalIds.PATTERN, message = SuspendMemberRequest.MEMBER)
        @JsonDeserialize(using = StrictJson.class) String memberId,
    @NotNull(message = SUSPENSION) @Pattern(regexp = DecimalIds.PATTERN, message = SUSPENSION)
        @JsonDeserialize(using = StrictJson.class) String suspensionId,
    @NotNull(message = REASON) @JsonDeserialize(using = StrictJson.class) String reason) {

  static final String SUSPENSION = "정지 ID를 확인해 주세요.";
  static final String REASON = "해제 사유는 1~500자로 입력해 주세요.";

  @AssertTrue(message = SuspendMemberRequest.MEMBER)
  boolean isMemberIdInRange() {
    return DecimalIds.inRange(memberId);
  }

  @AssertTrue(message = SUSPENSION)
  boolean isSuspensionIdInRange() {
    return DecimalIds.inRange(suspensionId);
  }

  @AssertTrue(message = REASON)
  boolean isReasonLength() {
    return DecimalIds.reasonLength(reason);
  }

  LiftMemberSuspensionCommand toCommand(Long adminId) {
    return new LiftMemberSuspensionCommand(adminId, Long.valueOf(memberId), Long.valueOf(suspensionId), reason);
  }
}
