package com.pawmento.pet.domain.exception;

public final class InvalidStoredSpeciesInformationException extends IllegalStateException {
	public InvalidStoredSpeciesInformationException() {
		super("저장된 동물 종류와 직접 입력 이름의 조합이 올바르지 않습니다.");
	}
}
