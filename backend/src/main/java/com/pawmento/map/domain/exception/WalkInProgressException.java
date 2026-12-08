package com.pawmento.map.domain.exception;

import com.pawmento.global.exception.StateConflictException;

public class WalkInProgressException extends StateConflictException {

	public WalkInProgressException() {
		super("진행 중인 산책은 끝낸 뒤 지울 수 있어요.");
	}

}
