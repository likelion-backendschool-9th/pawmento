package com.pawmento.pet.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import com.pawmento.pet.domain.exception.InvalidStoredBirthInformationException;

class PetBirthYearTest {
	@Test
	@DisplayName("#178-S3 복원할 때 날짜와 연도 전용 값의 동시 저장 상태를 거절한다")
	void cannotRestoreBoth() {
		assertThatThrownBy(() -> Pet.restore(1L, 1L, "보리", "abcd", PetSpecies.DOG, null,
				LocalDate.of(2020, 5, 12), PetMode.ACTIVE, 0L, null, 2020))
				.isInstanceOf(InvalidStoredBirthInformationException.class);
	}
}
