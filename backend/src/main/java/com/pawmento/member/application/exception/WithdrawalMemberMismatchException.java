package com.pawmento.member.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

// 탈퇴 창에서 본인 확인을 받은 회원과 지금 로그인한 회원이 다르다(다른 탭에서 계정을 바꿈). 403으로 나간다 (#155-S27)
public class WithdrawalMemberMismatchException extends PermissionDeniedException {

	public WithdrawalMemberMismatchException() {
		super("로그인한 계정이 바뀌어 탈퇴하지 않았어요. 다시 확인해 주세요.");
	}
}
