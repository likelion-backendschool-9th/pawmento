package com.pawmento.pet.adapter.in.web;

import com.pawmento.pet.adapter.in.web.exception.InvalidPetBirthRequestException;

import tools.jackson.databind.JsonNode;

record PetBirthRequest(Integer year, Integer month, String precision) {

	static PetBirthRequest parse(JsonNode year, JsonNode month, JsonNode precision, JsonNode day) {
		if (hasValue(day)) {
			throw new InvalidPetBirthRequestException("출생 일은 생일 날짜에 포함해 입력해 주세요.");
		}
		if (hasValue(precision) && !precision.isString()) {
			throw new InvalidPetBirthRequestException("출생 정보의 입력 범위를 문자열로 입력해 주세요.");
		}
		return new PetBirthRequest(parseInteger(year, "출생 연도는"), parseInteger(month, "출생 월은"),
				hasValue(precision) ? precision.stringValue() : null);
	}

	private static Integer parseInteger(JsonNode value, String fieldLabel) {
		if (!hasValue(value)) {
			return null;
		}
		if (!value.isIntegralNumber() || !value.canConvertToInt()) {
			throw new InvalidPetBirthRequestException(fieldLabel + " JSON 정수로 입력해 주세요.");
		}
		return value.intValue();
	}

	private static boolean hasValue(JsonNode value) {
		return value != null && !value.isNull();
	}
}
