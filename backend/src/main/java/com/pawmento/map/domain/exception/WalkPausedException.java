package com.pawmento.map.domain.exception;

import com.pawmento.global.exception.StateConflictException;

public class WalkPausedException extends StateConflictException {
	public WalkPausedException() {
		super("일시정지 중인 산책에는 위치를 기록할 수 없습니다.");
	}
}
