package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 정지 안내 메일을 이미 보냈다. 메일은 정지마다 한 통이다 (#1017-R7)
public class SuspensionNoticeAlreadySentException extends StateConflictException {

	public SuspensionNoticeAlreadySentException() {
		super("이미 안내 메일을 보냈어요.");
	}
}
