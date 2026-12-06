package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StorageUnavailableException;

// 회원 위치 게이트를 정해진 시간 안에 잡지 못했거나 게이트 연결이 끊겼다. 503 (#597 경합 8)
public class MemberLocationGateUnavailableException extends StorageUnavailableException {

	public MemberLocationGateUnavailableException(Throwable cause) {
		super("위치 처리 잠금을 확보하지 못했습니다. 잠시 후 다시 시도해 주세요.", cause);
	}
}
