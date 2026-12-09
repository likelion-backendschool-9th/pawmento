package com.pawmento.admin.application.port.in;

public record SuspendMemberResult(MemberSuspensionView suspension, boolean mailSent) {
}
