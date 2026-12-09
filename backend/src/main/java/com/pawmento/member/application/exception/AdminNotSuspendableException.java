package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 관리자 계정(자기 자신 포함)은 정지하지 않는다 (#1017-R1)
public class AdminNotSuspendableException extends StateConflictException {

	public AdminNotSuspendableException() {
		super("관리자 계정은 정지할 수 없어요.");
	}
}
