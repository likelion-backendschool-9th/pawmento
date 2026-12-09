package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.MemberSuspensionHistoryQuery;
import com.pawmento.global.web.StrictJson;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.annotation.JsonDeserialize;

// 정지 상태와 이력 (#1017-R4)
record MemberSuspensionHistoryRequest(
    @NotNull(message = SuspendMemberRequest.MEMBER)
        @Pattern(regexp = DecimalIds.PATTERN, message = SuspendMemberRequest.MEMBER)
        @JsonDeserialize(using = StrictJson.class) String memberId) {

  @AssertTrue(message = SuspendMemberRequest.MEMBER)
  boolean isMemberIdInRange() {
    return DecimalIds.inRange(memberId);
  }

  MemberSuspensionHistoryQuery toQuery(Long adminId) {
    return new MemberSuspensionHistoryQuery(adminId, Long.valueOf(memberId));
  }
}
