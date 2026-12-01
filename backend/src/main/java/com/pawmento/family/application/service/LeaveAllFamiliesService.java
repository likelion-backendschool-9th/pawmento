package com.pawmento.family.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.port.in.LeaveAllFamiliesCommand;
import com.pawmento.family.application.port.in.LeaveAllFamiliesUseCase;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.application.port.out.DeletePetInviteCodesByIssuerPort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.family.domain.PetFamilyMember;

import lombok.RequiredArgsConstructor;

// 탈퇴한 회원은 다른 회원의 반려동물 가족에서 바로 빠지고, 복구해도 돌아오지 않는다(#155 Q4, S21).
// 가족이 스스로 나가기(LeaveFamilyUseCase)와 같은 순서로, 반려동물마다 소유주를 잠그고 가족 줄과 그 회원이 만든 코드를 지운다
@Service
@RequiredArgsConstructor
public class LeaveAllFamiliesService implements LeaveAllFamiliesUseCase {

	private final LoadPetFamilyMemberPort loadPetFamilyMemberPort;

	private final LockPetOwnerPort lockPetOwnerPort;

	private final DeletePetFamilyMemberPort deletePetFamilyMemberPort;

	private final DeletePetInviteCodesByIssuerPort deletePetInviteCodesByIssuerPort;

	// 여러 반려동물의 잠금을 반려동물 id 순서로 잡는다. 다른 요청과 잠그는 순서가 엇갈려 서로 기다리는 일을 막는다
	@Override
	@Transactional
	public void leaveAll(LeaveAllFamiliesCommand command) {
		List<Long> petIds = loadPetFamilyMemberPort.loadByMemberId(command.memberId()).stream()
				.map(PetFamilyMember::getPetId)
				.sorted()
				.toList();
		for (Long petId : petIds) {
			lockPetOwnerPort.lockOwnerId(petId);
			deletePetFamilyMemberPort.delete(petId, command.memberId());
			deletePetInviteCodesByIssuerPort.deleteByIssuer(petId, command.memberId());
		}
	}

}