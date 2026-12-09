package com.pawmento.member.application.port.in;

// 관리자 권한과 회원 조회 대상은 관리자 쪽이 먼저 확인한다 (#1017-R1)
public record SuspendMemberCommand(Long memberId, int days, String reason, Long suspendedBy) {
}
