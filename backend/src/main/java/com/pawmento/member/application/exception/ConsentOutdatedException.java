package com.pawmento.member.application.exception;

// 화면이 옛 버전의 약관을 보고 동의했다. 409 CONSENT_OUTDATED로 나간다 (#506-S4)
// 공통 409(CONFLICT)와 코드가 달라 공통 예외를 상속하지 않고 MemberExceptionHandler가 바꾼다
public class ConsentOutdatedException extends RuntimeException {

	public ConsentOutdatedException() {
		super("약관이 바뀌었습니다. 다시 확인해 주세요.");
	}

}
