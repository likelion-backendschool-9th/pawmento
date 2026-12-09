package com.pawmento.admin.application.port.in;

import java.time.Instant;

// 관리자에게 보이는 정지 한 건 (#1017-R1·R2·R4). 회원 이메일은 담지 않는다 (#645-R2)
public record MemberSuspensionView(Long suspensionId, Instant startsAt, Instant endsAt, String reason,
    Long suspendedBy, Instant liftedAt, Long liftedBy, String liftReason, Instant noticeAttemptedAt, Instant noticeSentAt,
    Instant noticeFailedAt) {
}
