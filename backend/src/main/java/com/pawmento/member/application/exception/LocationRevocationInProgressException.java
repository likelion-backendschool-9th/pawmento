package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 전체 철회의 파기가 끝나기 전에는 다시 동의할 수 없다. 409 (#597-S5)
public class LocationRevocationInProgressException extends StateConflictException {

	public LocationRevocationInProgressException() {
		super("기존 위치정보를 삭제하고 있어요. 삭제가 끝난 뒤 다시 동의해 주세요.");
	}
}
