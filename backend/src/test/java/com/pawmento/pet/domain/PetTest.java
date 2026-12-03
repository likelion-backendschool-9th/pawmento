package com.pawmento.pet.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.pet.domain.exception.InvalidPetProfileException;
import com.pawmento.pet.domain.exception.InvalidStoredSpeciesInformationException;
import com.pawmento.pet.domain.exception.PetOwnershipViolationException;

class PetTest {
	private Pet pet() {
		return Pet.create(1L, "콩이", "abcd", PetSpecies.DOG, null, null, LocalDate.of(2026, 11, 17));
	}

	@Test
	@DisplayName("#46-S9 소유자 판단은 도메인이 수행하고 다른 회원을 거절한다")
	void ownershipBelongsToDomain() {
		Pet pet = pet();
		assertThatCode(() -> pet.requireOwnedBy(1L)).doesNotThrowAnyException();
		assertThatThrownBy(() -> pet.requireOwnedBy(2L)).isInstanceOf(PetOwnershipViolationException.class);
		assertThatThrownBy(() -> pet.requireOwnedBy(null)).isInstanceOf(PetOwnershipViolationException.class);
	}

	@Test
	@DisplayName("#85-S14 이름 없는 직접 입력 종류로 생성하거나 변경할 수 없다")
	void customSpeciesRequiresNameOnWrites() {
		LocalDate today = LocalDate.of(2026, 11, 17);
		assertThatThrownBy(() -> Pet.create(1L, "콩이", "abcd", PetSpecies.CUSTOM, null, null, today))
				.isInstanceOf(InvalidPetProfileException.class);
		Pet pet = pet();
		assertThatThrownBy(() -> pet.edit("다른 이름", PetSpecies.CUSTOM, null, null, today))
				.isInstanceOf(InvalidPetProfileException.class);
		assertThat(pet.getName()).isEqualTo("콩이");
		assertThat(pet.getSpecies()).isEqualTo(PetSpecies.DOG);
	}

	@Test
	@DisplayName("#85-S17 직접 입력 이름이 공백뿐이거나 여러 줄이면 저장값으로 복원하지 않는다")
	void validatesStoredSpeciesName() {
		for (String name : Arrays.asList(null, "\u00a0\u3000\ufeff", "저빌\u2028친구", "가".repeat(101))) {
			assertThatThrownBy(() -> restore(PetSpecies.CUSTOM, name))
					.isInstanceOf(InvalidStoredSpeciesInformationException.class);
		}
		assertThatThrownBy(() -> restore(PetSpecies.DOG, "저빌"))
				.isInstanceOf(InvalidStoredSpeciesInformationException.class);
		assertThat(restore(PetSpecies.CUSTOM, "저빌\u3000친구").getCustomSpeciesName()).isEqualTo("저빌\u3000친구");
	}

	private Pet restore(PetSpecies species, String customName) {
		return Pet.restore(2L, 1L, "콩이", "abcd", species, null, null, PetMode.ACTIVE,
				0L, null, null, null, customName);
	}

	@Test
	@DisplayName("#46-S7 잘못된 모드는 전용 예외를 던지고 기존 모드를 유지한다")
	void invalidModeKeepsState() {
		Pet pet = pet();
		assertThatThrownBy(() -> pet.changeMode(null)).isInstanceOf(InvalidPetProfileException.class);
		assertThat(pet.getMode()).isEqualTo(PetMode.ACTIVE);
	}
}
