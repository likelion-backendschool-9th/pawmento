package com.pawmento.member.application.port.in;

public record ResendSuspensionNoticeCommand(Long memberId, Long suspensionId) {
}
