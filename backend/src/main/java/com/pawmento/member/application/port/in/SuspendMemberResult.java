package com.pawmento.member.application.port.in;

// mailSent는 발송 절차가 끝난 뒤 안내 메일을 보낸 상태인지다. 다른 관리자의 다시 보내기가 먼저 보냈어도 true다 (#1017-R7)
public record SuspendMemberResult(MemberSuspensionResult suspension, boolean mailSent) {
}
