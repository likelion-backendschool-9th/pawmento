package com.pawmento.pet.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.pet.domain.exception.InvalidStoredSpeciesInformationException;

class PetTest {
	@Test
	@DisplayName("#85-S17 직접 입력 이름이 공백뿐이거나 여러 줄이면 저장값으로 복원하지 않는다")
	void validatesStoredSpeciesName() {
		for (String name : Arrays.asList(null, "\u00a0\u3000\ufeff", "저빌\u2028친구", "가".repeat(101))) {
			assertThatThrownBy(() -> restore(PetSpecies.CUSTOM, name))
					.as("저장된 직접 입력 이름: %s", name)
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
}
