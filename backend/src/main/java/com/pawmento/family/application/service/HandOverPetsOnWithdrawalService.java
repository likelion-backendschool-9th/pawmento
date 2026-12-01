package com.pawmento.family.application.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.family.application.exception.InvalidPetHandOverException;
import com.pawmento.family.application.port.in.HandOverPetsOnWithdrawalCommand;
import com.pawmento.family.application.port.in.HandOverPetsOnWithdrawalUseCase;
import com.pawmento.family.application.port.out.ChangePetOwnerPort;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.application.port.out.DeletePetInviteCodesByIssuerPort;
import com.pawmento.family.application.port.out.ListOwnedPetIdsPort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.family.domain.PetFamilyMember;

import lombok.RequiredArgsConstructor;

// 탈퇴 트랜잭션 안에서 부른다. 하나라도 맞지 않으면 예외로 탈퇴 전체가 롤백된다 (#155-S19)
@Service
@RequiredArgsConstructor
public class HandOverPetsOnWithdrawalService implements HandOverPetsOnWithdrawalUseCase {

	private final ListOwnedPetIdsPort listOwnedPetIdsPort;

	private final LockPetOwnerPort lockPetOwnerPort;

	private final LoadPetFamilyMemberPort loadPetFamilyMemberPort;

	private final DeletePetFamilyMemberPort deletePetFamilyMemberPort;

	private final DeletePetInviteCodesByIssuerPort deletePetInviteCodesByIssuerPort;

	private final ChangePetOwnerPort changePetOwnerPort;

	@Override
	@Transactional
	public void handOver(HandOverPetsOnWithdrawalCommand command) {
		Long memberId = command.memberId();
		List<Long> owned = listOwnedPetIdsPort.listOwnedPetIds(memberId).stream().sorted().toList();
		Map<Long, Long> chosen = chosenHeirs(command, owned);

		// 다른 요청과 잠그는 순서가 엇갈리지 않게 반려동물 id 순서로 잠근다
		for (Long petId : owned) {
			Long ownerId = lockPetOwnerPort.lockOwnerId(petId).orElse(null);
			if (!memberId.equals(ownerId)) {
				continue; // 잠금을 기다리는 사이 이미 다른 이전이 끝났다
			}
			// 넘기든 보관하든 탈퇴자가 발급한 코드는 더 쓸 수 없다
			deletePetInviteCodesByIssuerPort.deleteByIssuer(petId, memberId);

			Long heir = chosen.containsKey(petId) ? chosen.get(petId) : earliestFamily(petId);
			if (heir == null) {
				continue; // 가족이 없으면 그대로 보관한다 (#155-S5)
			}
			// 받는 사람은 소유주가 되므로 가족 줄을 지운다. 지운 줄이 없으면 가족이 아니다 (#155-S6)
			if (!deletePetFamilyMemberPort.delete(petId, heir)) {
				throw new InvalidPetHandOverException();
			}
			changePetOwnerPort.changeOwner(petId, memberId, heir);
		}
	}

	// 고른 반려동물이 내 것이 아니거나, 같은 반려동물을 두 번 골랐거나, 값이 비었으면 400
	private Map<Long, Long> chosenHeirs(HandOverPetsOnWithdrawalCommand command, List<Long> owned) {
		Map<Long, Long> chosen = new HashMap<>();
		if (command.transfers() == null) {
			return chosen;
		}
		for (HandOverPetsOnWithdrawalCommand.Transfer transfer : command.transfers()) {
			if (transfer == null || transfer.petId() == null || transfer.toMemberId() == null
					|| !owned.contains(transfer.petId())
					|| chosen.put(transfer.petId(), transfer.toMemberId()) != null) {
				throw new InvalidPetHandOverException();
			}
		}
		return chosen;
	}

	// 가장 먼저 가족이 된 회원. #133 반려동물 삭제의 이어받기와 같은 규칙이다 (#155-S7)
	private Long earliestFamily(Long petId) {
		List<PetFamilyMember> family = loadPetFamilyMemberPort.loadByPetId(petId);
		return family.isEmpty() ? null : family.get(0).getMemberId();
	}
}
