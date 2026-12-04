package com.pawmento.pet.application.exception;

import com.pawmento.global.exception.StateConflictException;

public class PetProfilePhotoRequiredException extends StateConflictException {

	public PetProfilePhotoRequiredException() {
		super("프로필 사진은 제거할 수 없어요. 다른 사진으로 교체해 주세요.");
	}

}
