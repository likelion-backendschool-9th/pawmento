package com.pawmento.member.application.exception;

// 위치정보 이용약관에 동의하지 않아 위치 기능을 쓸 수 없다. 화면은 동의 시트를 띄운다 (#506-S15)
public class LocationConsentRequiredException extends RuntimeException {

	public LocationConsentRequiredException() {
		super("위치정보 이용약관에 동의해야 쓸 수 있어요.");
	}

}
