package com.pawmento.member.application.port.in;

// 회원 행을 잠그고 지금 정지가 없을 때만 정지를 저장한다. 커밋한 뒤 안내 메일을 보낸다 (#1017-R1·R7).
// 정지 스위치가 꺼져 있으면 저장하지 않는다. 관리자 권한은 보지 않는다(부르는 쪽이 지금 ADMIN 역할을 확인한다)
public interface SuspendMemberUseCase {

	SuspendMemberResult suspend(SuspendMemberCommand command);
}
