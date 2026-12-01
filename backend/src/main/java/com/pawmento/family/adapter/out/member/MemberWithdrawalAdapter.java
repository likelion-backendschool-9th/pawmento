package com.pawmento.family.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.family.application.port.out.CheckMemberWithdrawnPort;
import com.pawmento.member.application.port.in.CheckMemberWithdrawnUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class MemberWithdrawalAdapter implements CheckMemberWithdrawnPort {

	private final CheckMemberWithdrawnUseCase checkMemberWithdrawn;

	@Override
	public boolean lockAndCheckWithdrawn(Long memberId) {
		return checkMemberWithdrawn.lockAndCheckWithdrawn(memberId);
	}

}