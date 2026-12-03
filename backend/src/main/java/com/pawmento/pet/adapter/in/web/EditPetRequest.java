package com.pawmento.pet.adapter.in.web;

import java.time.LocalDate;

import tools.jackson.databind.JsonNode;

import jakarta.validation.constraints.Size;

public record EditPetRequest(
		@Size(min = 1, max = 20, message = "이름은 1~20자로 입력해 주세요.")
		String name,

		String species,
		String customSpeciesName,

		@Size(max = 100, message = "품종은 100자까지 입력해 주세요.")
		String breed,

		LocalDate birthday,

		JsonNode birthYear,
		JsonNode birthMonth,
		JsonNode birthPrecision,
		JsonNode birthDay) {
}
