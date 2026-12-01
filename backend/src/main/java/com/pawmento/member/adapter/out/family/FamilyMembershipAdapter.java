package com.pawmento.member.adapter.out.family;

import java.util.List;

import org.springframework.stereotype.Component;

import com.pawmento.family.application.port.in.HandOverPetsOnWithdrawalCommand;
import com.pawmento.family.application.port.in.HandOverPetsOnWithdrawalUseCase;
import com.pawmento.family.application.port.in.LeaveAllFamiliesCommand;
import com.pawmento.family.application.port.in.LeaveAllFamiliesUseCase;
import com.pawmento.member.application.port.in.WithdrawMemberCommand;
import com.pawmento.member.application.port.out.HandOverOwnedPetsPort;
import com.pawmento.member.application.port.out.LeaveAllFamiliesPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class FamilyMembershipAdapter implements LeaveAllFamiliesPort, HandOverOwnedPetsPort {

	private final LeaveAllFamiliesUseCase leaveAllFamilies;

	private final HandOverPetsOnWithdrawalUseCase handOverPets;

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

}
