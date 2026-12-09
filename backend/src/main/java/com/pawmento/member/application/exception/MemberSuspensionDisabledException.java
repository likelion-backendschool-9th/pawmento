package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 정지 스위치(pawmento.member.suspension.enabled)가 꺼져 있다. 쓰기 제한이 배포되기 전에는 정지를 받지 않는다 (#1017-R1)
public class MemberSuspensionDisabledException extends StateConflictException {

	public MemberSuspensionDisabledException() {
		super("이용 정지는 아직 쓸 수 없어요.");
	}
}
