package com.pawmento.notice.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 읽은 version이 지금 값과 다르다. 다른 관리자가 먼저 고쳤다 (#1065-R2)
public final class NoticeConflictException extends StateConflictException {
	public NoticeConflictException() {
		super("다른 관리자가 먼저 바꿨어요. 최신 공지를 불러와 주세요.");
	}
}
