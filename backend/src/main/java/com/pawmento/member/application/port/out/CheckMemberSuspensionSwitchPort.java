package com.pawmento.member.application.port.out;

// 정지 스위치(pawmento.member.suspension.enabled). 꺼져 있으면 정지를 받지 않는다 (#1017-R1)
public interface CheckMemberSuspensionSwitchPort {

	boolean enabled();
}
