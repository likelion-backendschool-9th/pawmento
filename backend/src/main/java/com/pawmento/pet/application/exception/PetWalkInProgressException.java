package com.pawmento.pet.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 진행 중인 산책이 있으면 기억의 정원으로 바꾸지 않는다 (#979-S5)
public class PetWalkInProgressException extends StateConflictException {

	public PetWalkInProgressException() {
		super("산책을 끝낸 뒤 기억의 정원으로 바꿀 수 있어요.");
	}

}
