package com.pawmento.community.application.port.out;

public interface CheckMemberSuspensionPort {

	// 정지 중인 회원이면 member가 던지는 예외가 그대로 올라간다(403 MEMBER_SUSPENDED, #1017-R3). 정지 판단은 member가 한다
	void requireNotSuspended(Long memberId);

}
