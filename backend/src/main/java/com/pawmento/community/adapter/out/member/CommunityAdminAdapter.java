package com.pawmento.community.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.out.CheckCommunityAdminPort;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class CommunityAdminAdapter implements CheckCommunityAdminPort {

	private final GetMemberUseCase members;

	@Override
	public boolean isAdmin(Long memberId) {
		try {
			return "ADMIN".equals(members.get(new GetMemberQuery(memberId)).role());
		}
		catch (MemberNotFoundException missing) {
			return false;
		}
	}

}
