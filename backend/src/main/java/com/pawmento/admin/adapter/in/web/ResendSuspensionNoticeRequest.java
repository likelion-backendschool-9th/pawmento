package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.ResendSuspensionNoticeCommand;
import com.pawmento.global.web.StrictJson;
import com.pawmento.global.web.StrictJsonOrNull;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 정지 안내 메일 다시 보내기 (#1017-R7). 받는 주소는 member가 가입 이메일로 정한다.
// resendInDoubt는 JSON 불리언만 받고 생략하면 false다. 지난 시도의 결과를 모를 때 관리자가 중복을 감수하고 고르면 true로 보낸다
record ResendSuspensionNoticeRequest(
    @NotNull(message = SuspendMemberRequest.MEMBER)
        @Pattern(regexp = DecimalIds.PATTERN, message = SuspendMemberRequest.MEMBER)
        @JsonDeserialize(using = StrictJson.class) String memberId,
    @NotNull(message = LiftMemberSuspensionRequest.SUSPENSION)
        @Pattern(regexp = DecimalIds.PATTERN, message = LiftMemberSuspensionRequest.SUSPENSION)
        @JsonDeserialize(using = StrictJson.class) String suspensionId,
    @JsonDeserialize(using = StrictJsonOrNull.class) Boolean resendInDoubt) {

  @AssertTrue(message = SuspendMemberRequest.MEMBER)
  boolean isMemberIdInRange() {
    return DecimalIds.inRange(memberId);
  }

  @AssertTrue(message = LiftMemberSuspensionRequest.SUSPENSION)
  boolean isSuspensionIdInRange() {
    return DecimalIds.inRange(suspensionId);
  }

  ResendSuspensionNoticeCommand toCommand(Long adminId) {
    return new ResendSuspensionNoticeCommand(adminId, Long.valueOf(memberId), Long.valueOf(suspensionId),
        Boolean.TRUE.equals(resendInDoubt));
  }
}
