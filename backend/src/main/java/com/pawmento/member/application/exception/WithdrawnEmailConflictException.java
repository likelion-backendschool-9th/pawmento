package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 탈퇴 대기 중인 회원의 이메일로는 새로 가입하지 않고 복구로 안내한다 (#155-S13)
public class WithdrawnEmailConflictException extends StateConflictException {

	public WithdrawnEmailConflictException() {
		super("탈퇴를 신청한 계정의 이메일이에요. 로그인하면 복구할 수 있어요.");
	}
}
