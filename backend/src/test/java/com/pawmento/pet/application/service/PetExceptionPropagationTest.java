package com.pawmento.pet.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.EditPetCommand;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.AttachPetRegistrationPhotoPort;
import com.pawmento.pet.application.port.out.LockPetRegistrationPhotoPort;
import com.pawmento.pet.application.port.out.SavePetPort;
import com.pawmento.pet.domain.Pet;
import com.pawmento.pet.domain.exception.InvalidPetProfileException;

class PetExceptionPropagationTest {
	private final SavePetPort save = mock(SavePetPort.class);
	private final LoadPetPort load = mock(LoadPetPort.class);
	private final Clock clock = Clock.fixed(java.time.Instant.parse("2026-11-17T00:00:00Z"), ZoneOffset.UTC);

	@Test
	@DisplayName("#72-S1 수정 입력 오류와 등록 저장 장애는 같은 예외 인스턴스를 전파한다")
	void preservesEditAndCreateFailures() {
		Pet pet = mock(Pet.class);
		when(load.findById(2L)).thenReturn(Optional.of(pet));
		var invalidProfile = InvalidPetProfileException.invalidName();
		doThrow(invalidProfile).when(pet).edit(eq(" "), isNull(), isNull(), isNull(), isNull(), isNull(),
				any(LocalDate.class), isNull());
		assertThatThrownBy(() -> new EditPetService(load, save, clock)
			.edit(new EditPetCommand(1L, 2L, " ", null, null))).isSameAs(invalidProfile);
		verifyNoInteractions(save);

		PetTagGenerator tags = mock(PetTagGenerator.class);
		when(tags.nextTag(1L)).thenReturn("abcd");
		var storageFailure = new IllegalStateException("storage unavailable");
		when(save.save(any(Pet.class))).thenThrow(storageFailure);
		var lockPhoto = mock(LockPetRegistrationPhotoPort.class);
		when(lockPhoto.lockForRegistration(1L, 3L)).thenReturn(null);
		assertThatThrownBy(() -> new CreatePetService(save, tags, clock, load, lockPhoto,
			mock(AttachPetRegistrationPhotoPort.class))
			.create(new CreatePetCommand(1L, "콩이", "DOG", null, null, null, null, null, 3L))).isSameAs(storageFailure);
	}
}
