package com.pawmento.member.adapter.out.family;

import java.util.List;

import org.springframework.stereotype.Component;

import com.pawmento.family.application.port.in.HandOverPetsOnWithdrawalCommand;
import com.pawmento.family.application.port.in.HandOverPetsOnWithdrawalUseCase;
import com.pawmento.family.application.port.in.LeaveAllFamiliesCommand;
import com.pawmento.family.application.port.in.LeaveAllFamiliesUseCase;
import com.pawmento.family.application.port.in.ListFamilyQuery;
import com.pawmento.family.application.port.in.ListFamilyUseCase;
import com.pawmento.member.application.port.in.WithdrawMemberCommand;
import com.pawmento.member.application.port.out.CheckPetFamilyPort;
import com.pawmento.member.application.port.out.HandOverOwnedPetsPort;
import com.pawmento.member.application.port.out.LeaveAllFamiliesPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class FamilyMembershipAdapter implements LeaveAllFamiliesPort, HandOverOwnedPetsPort, CheckPetFamilyPort {

	private final LeaveAllFamiliesUseCase leaveAllFamilies;

	private final HandOverPetsOnWithdrawalUseCase handOverPets;

	private final ListFamilyUseCase listFamily;

	@Override
	public void leaveAll(Long memberId) {
		leaveAllFamilies.leaveAll(new LeaveAllFamiliesCommand(memberId));
	}

	@Override
	public void handOver(Long memberId, List<WithdrawMemberCommand.PetTransfer> transfers) {
		List<HandOverPetsOnWithdrawalCommand.Transfer> familyTransfers = transfers.stream()
				.map(t -> t == null ? null : new HandOverPetsOnWithdrawalCommand.Transfer(t.petId(), t.toMemberId()))
				.toList();
		handOverPets.handOver(new HandOverPetsOnWithdrawalCommand(memberId, familyTransfers));
	}

	// 소유자로 가족 목록을 읽는다. members에는 소유자가 들어가지 않는다
	@Override
	public boolean hasFamily(Long ownerId, Long petId) {
		return !listFamily.list(new ListFamilyQuery(ownerId, petId)).members().isEmpty();
	}

}
