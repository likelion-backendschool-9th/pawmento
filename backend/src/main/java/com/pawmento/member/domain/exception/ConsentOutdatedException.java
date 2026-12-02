package com.pawmento.member.domain.exception;

import com.pawmento.global.exception.StateConflictException;

// 화면이 옛 버전의 약관을 보고 동의했다. 409 CONSENT_OUTDATED로 나간다 (#506-S4)
public class ConsentOutdatedException extends StateConflictException {

	public ConsentOutdatedException() {
		super("약관이 바뀌었습니다. 다시 확인해 주세요.");
	}

}
