package com.pawmento.community.application.service;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.exception.PetRequiredException;
import com.pawmento.community.application.port.out.CheckAccessiblePetPort;
import com.pawmento.community.application.port.out.CheckCommunityAdminPort;
import com.pawmento.community.application.port.out.CheckMemberSuspensionPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CommunityAccess {

	private final CheckCommunityAdminPort admins;
	private final CheckAccessiblePetPort pets;
	private final CheckMemberSuspensionPort suspensions;

	void requireAccess(Long memberId) {
		if (!pets.hasAccessiblePet(memberId) && !admins.isAdmin(memberId)) {
			throw new PetRequiredException();
		}
	}

	// 남에게 보이는 쓰기(글·댓글 쓰기와 고치기, 좋아요 누르기)는 반려동물 확인 뒤에 정지를 본다.
	// 반려동물이 없으면 지금처럼 PET_REQUIRED다 (#1017-R3)
	void requireWriteAccess(Long memberId) {
		requireAccess(memberId);
		suspensions.requireNotSuspended(memberId);
	}

}
