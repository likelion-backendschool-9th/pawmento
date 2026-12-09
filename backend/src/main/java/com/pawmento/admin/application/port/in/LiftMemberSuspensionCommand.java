package com.pawmento.admin.application.port.in;

public record LiftMemberSuspensionCommand(Long adminId, Long memberId, Long suspensionId, String reason) {
}
