package com.pawmento.admin.application.port.in;

public record ResendSuspensionNoticeCommand(Long adminId, Long memberId, Long suspensionId, boolean resendInDoubt) {
}
