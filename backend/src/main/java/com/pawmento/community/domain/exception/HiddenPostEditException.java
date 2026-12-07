package com.pawmento.community.domain.exception;

import com.pawmento.global.exception.StateConflictException;

public class HiddenPostEditException extends StateConflictException {

	public HiddenPostEditException() {
		super("숨겨진 글은 수정할 수 없어요.");
	}

}
