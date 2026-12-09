package com.pawmento.member.application.port.in;

// reason은 관리자만 보는 해제 사유다 (#1017-R2)
public record LiftMemberSuspensionCommand(Long memberId, Long suspensionId, String reason, Long liftedBy) {
}
