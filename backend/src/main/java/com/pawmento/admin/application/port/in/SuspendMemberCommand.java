package com.pawmento.admin.application.port.in;

public record SuspendMemberCommand(Long adminId, Long memberId, int days, String reason) {
}
