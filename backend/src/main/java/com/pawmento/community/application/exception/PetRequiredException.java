package com.pawmento.community.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

public class PetRequiredException extends PermissionDeniedException {

	public PetRequiredException() {
		super("커뮤니티를 이용하려면 접근 가능한 반려동물이 필요합니다.");
	}

}
