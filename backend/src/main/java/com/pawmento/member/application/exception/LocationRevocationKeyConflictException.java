package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 같은 철회 요청 키를 다른 동의 세대에 썼다. 409 (#597 공통 회원 동의와 API 경계)
public class LocationRevocationKeyConflictException extends StateConflictException {

	public LocationRevocationKeyConflictException() {
		super("같은 요청을 다른 동의 상태로 다시 보낼 수 없어요. 다시 확인해 주세요.");
	}
}
