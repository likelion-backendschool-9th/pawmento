package com.pawmento.member.adapter.out.family;

import org.springframework.stereotype.Component;

import com.pawmento.family.application.port.in.LeaveAllFamiliesCommand;
import com.pawmento.family.application.port.in.LeaveAllFamiliesUseCase;
import com.pawmento.member.application.port.out.LeaveAllFamiliesPort;

import lombok.RequiredArgsConstructor;

// member가 family의 입력 포트를 부르는 곳. family가 member를 부르는 MemberProfileAdapter와 같은 모양이다
@Component
@RequiredArgsConstructor
class FamilyMembershipAdapter implements LeaveAllFamiliesPort {

	private final LeaveAllFamiliesUseCase leaveAllFamilies;

	@Override
	public void leaveAll(Long memberId) {
		leaveAllFamilies.leaveAll(new LeaveAllFamiliesCommand(memberId));
	}

}