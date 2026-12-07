package com.pawmento.map.domain.exception;

import com.pawmento.global.exception.StateConflictException;

public class WalkPauseStateConflictException extends StateConflictException {

	public WalkPauseStateConflictException() {
		super("산책 상태가 바뀌었어요. 다시 확인해 주세요.");
	}

}
