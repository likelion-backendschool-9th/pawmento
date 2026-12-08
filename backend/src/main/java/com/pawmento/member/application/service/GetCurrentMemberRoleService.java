package com.pawmento.member.application.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.GetCurrentMemberRoleUseCase;
import com.pawmento.member.application.port.out.LoadCurrentMemberRolePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetCurrentMemberRoleService implements GetCurrentMemberRoleUseCase {

	private final LoadCurrentMemberRolePort roles;

	@Override
	@Transactional(readOnly = true)
	public Optional<String> currentRole(Long memberId) {
		if (memberId == null || memberId <= 0) {
			return Optional.empty();
		}
		return roles.loadCurrentRole(memberId).map(Enum::name);
	}

}
