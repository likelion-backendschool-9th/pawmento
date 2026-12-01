package com.pawmento.pet.domain.exception;

public final class InvalidStoredBirthInformationException extends IllegalStateException {
	public InvalidStoredBirthInformationException() {
		super("저장된 생일·출생 연도·출생 월의 조합이 올바르지 않습니다.");
	}
}
