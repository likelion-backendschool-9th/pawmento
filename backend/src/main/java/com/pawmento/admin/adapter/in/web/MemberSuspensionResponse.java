package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.MemberSuspensionView;
import java.time.Instant;

// ID는 십진 문자열, 시각은 UTC ISO-8601이다. 해제하지 않았으면 해제 칸, 메일을 아직 보내지 않았으면 메일 칸이 null이다 (#1017-R4)
record MemberSuspensionResponse(String suspensionId, Instant startsAt, Instant endsAt, String reason,
    String suspendedBy, Instant liftedAt, String liftedBy, String liftReason, Instant noticeSentAt,
    Instant noticeFailedAt) {

  static MemberSuspensionResponse from(MemberSuspensionView s) {
    return s == null ? null : new MemberSuspensionResponse(id(s.suspensionId()), s.startsAt(), s.endsAt(), s.reason(),
        id(s.suspendedBy()), s.liftedAt(), id(s.liftedBy()), s.liftReason(), s.noticeSentAt(), s.noticeFailedAt());
  }

  private static String id(Long value) {
    return value == null ? null : String.valueOf(value);
  }
}
