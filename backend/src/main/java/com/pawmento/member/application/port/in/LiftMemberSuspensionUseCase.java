package com.pawmento.member.application.port.in;

// 그 회원의 지금 정지만 해제한다. 이미 해제됐거나 기간이 끝났거나 다른 정지면 충돌이다 (#1017-R2)
public interface LiftMemberSuspensionUseCase {

	MemberSuspensionResult lift(LiftMemberSuspensionCommand command);
}
