package com.pawmento.pet.application.service;

import java.util.Objects;

import com.pawmento.pet.application.port.out.LoadPetFamilyMembershipPort;
import com.pawmento.pet.domain.Pet;

// 소유자이거나 현재 가족이면 반려동물에 접근할 수 있다. 조회와 기본 아이 선택이 같은 판단을 쓴다
final class PetAccess {

	private PetAccess() {
	}

	static boolean canAccess(Pet pet, Long memberId, LoadPetFamilyMembershipPort family) {
		return Objects.equals(pet.getOwnerMemberId(), memberId) || family.exists(pet.getId(), memberId);
	}

}
