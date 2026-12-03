package com.pawmento.pet.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

public class InvalidPetProfileException extends RuleViolationException {
	private InvalidPetProfileException(String message) {
		super(message);
	}

	public static InvalidPetProfileException invalidMode() {
		return new InvalidPetProfileException("모드를 선택해 주세요.");
	}

	public static InvalidPetProfileException missingOwner() {
		return new InvalidPetProfileException("소유자가 필요합니다.");
	}

	public static InvalidPetProfileException missingTag() {
		return new InvalidPetProfileException("태그가 필요합니다.");
	}

	public static InvalidPetProfileException invalidName() {
		return new InvalidPetProfileException("이름은 1~20자로 입력해 주세요.");
	}

	public static InvalidPetProfileException invalidSpecies() {
		return new InvalidPetProfileException("반려동물의 종류를 선택해 주세요.");
	}

	public static InvalidPetProfileException invalidCustomSpeciesName() {
		return new InvalidPetProfileException("직접 입력한 동물 종류는 한 줄로 1~100자까지 입력해 주세요.");
	}

	public static InvalidPetProfileException invalidBirthYear() {
		return new InvalidPetProfileException("출생 연도는 1900년부터 올해까지 입력해 주세요.");
	}

	public static InvalidPetProfileException inconsistentBirthYear() {
		return new InvalidPetProfileException("생일과 출생 연도가 일치해야 합니다.");
	}

	public static InvalidPetProfileException invalidBirthMonth() {
		return new InvalidPetProfileException("출생 월은 1~12월이며 미래의 월일 수 없습니다.");
	}

	public static InvalidPetProfileException inconsistentBirthPrecision() {
		return new InvalidPetProfileException("출생 정보의 입력 범위와 날짜가 일치해야 합니다.");
	}

	public static InvalidPetProfileException futureBirthday() {
		return new InvalidPetProfileException("생일은 오늘 이전으로 입력해 주세요.");
	}

}
