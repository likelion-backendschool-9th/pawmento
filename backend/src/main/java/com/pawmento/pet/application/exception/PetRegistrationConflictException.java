package com.pawmento.pet.application.exception;

import com.pawmento.global.exception.StateConflictException;

public class PetRegistrationConflictException extends StateConflictException {

	public PetRegistrationConflictException() {
		super("이미 사용한 사진으로 다시 등록할 수 없어요.");
	}

}
