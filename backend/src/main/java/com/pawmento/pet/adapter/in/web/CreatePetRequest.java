package com.pawmento.pet.adapter.in.web;

import java.time.LocalDate;

import tools.jackson.databind.JsonNode;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreatePetRequest(
		@NotBlank(message = "이름은 1~20자로 입력해 주세요.")
		@Size(max = 20, message = "이름은 1~20자로 입력해 주세요.")
		String name,

		@NotBlank(message = "반려동물의 종류를 선택해 주세요.")
		String species,
		String customSpeciesName,

		LocalDate birthday,

		JsonNode birthYear,
		JsonNode birthMonth,
		JsonNode birthPrecision,
		JsonNode birthDay,
		@NotNull(message = "프로필 사진을 선택해 주세요.") @Positive Long profilePhotoAssetId,

		// 첫 등록에서 고른 시작 모드(ACTIVE·GARDEN). 생략하거나 null이면 ACTIVE다 (#888-R1)
		String mode) {
}
