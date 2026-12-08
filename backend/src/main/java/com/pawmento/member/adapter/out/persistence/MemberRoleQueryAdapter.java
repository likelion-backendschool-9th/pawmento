package com.pawmento.member.adapter.out.persistence;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.LoadCurrentMemberRolePort;
import com.pawmento.member.domain.MemberRole;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class MemberRoleQueryAdapter implements LoadCurrentMemberRolePort {

	private final MemberJpaRepository members;

	@Override
	public Optional<MemberRole> loadCurrentRole(Long memberId) {
		return members.findCurrentRole(memberId);
	}

}
