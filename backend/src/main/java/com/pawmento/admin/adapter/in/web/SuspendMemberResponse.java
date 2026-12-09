package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.SuspendMemberResult;
import java.time.Instant;

// 새 정지 필드에 mailSent를 더한다. false면 화면이 '메일 다시 보내기'를 안내한다 (#1017-R1·R7)
record SuspendMemberResponse(String suspensionId, Instant startsAt, Instant endsAt, String reason,
    String suspendedBy, Instant noticeSentAt, boolean mailSent) {
  static SuspendMemberResponse from(SuspendMemberResult result) {
    var s = MemberSuspensionResponse.from(result.suspension());
    return new SuspendMemberResponse(s.suspensionId(), s.startsAt(), s.endsAt(), s.reason(), s.suspendedBy(),
        s.noticeSentAt(), result.mailSent());
  }
}
