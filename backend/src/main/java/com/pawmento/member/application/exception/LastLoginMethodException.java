package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 떼면 로그인할 방법이 하나도 남지 않는다. 409 (#109-S13·S14)
public class LastLoginMethodException extends StateConflictException {

	public LastLoginMethodException() {
		super("마지막 로그인 방법은 해제할 수 없어요. 다른 소셜 계정을 먼저 연결해 주세요.");
	}
}
