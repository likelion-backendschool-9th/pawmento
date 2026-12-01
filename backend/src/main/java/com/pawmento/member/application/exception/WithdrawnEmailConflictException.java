package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 탈퇴 대기 중인 회원의 이메일로는 새로 가입하지 않고 복구로 안내한다 (#155-S13)
public class WithdrawnEmailConflictException extends StateConflictException {

	public WithdrawnEmailConflictException() {
		super("탈퇴를 신청한 계정의 이메일이에요. 복구 가능 기간 안에는 기존 가입 방법으로 로그인해 복구할 수 있어요.");
	}
}
