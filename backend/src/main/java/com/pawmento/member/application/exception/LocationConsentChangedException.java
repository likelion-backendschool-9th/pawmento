package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 위치를 쓰기 시작할 때 읽은 동의 세대와 지금 세대가 다르다. 중간에 철회·재동의가 끼었다. 409 (#597 경합 1·3)
public class LocationConsentChangedException extends StateConflictException {

	public LocationConsentChangedException() {
		super("위치 동의 상태가 바뀌었어요. 다시 확인해 주세요.");
	}
}
