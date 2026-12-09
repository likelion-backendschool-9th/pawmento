package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 지금 정지 중인 회원을 다시 정지하려 했다. 기간을 바꾸려면 해제하고 새로 정지한다 (#1017-R1)
public class MemberAlreadySuspendedException extends StateConflictException {

	public MemberAlreadySuspendedException() {
		super("이미 정지된 회원이에요. 해제한 뒤 다시 정지해 주세요.");
	}
}
