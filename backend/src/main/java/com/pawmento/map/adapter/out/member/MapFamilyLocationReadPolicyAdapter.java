package com.pawmento.map.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.out.LoadMapFamilyLocationReadPolicyPort;
import com.pawmento.member.application.port.in.GetFamilyLocationReadPolicyUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class MapFamilyLocationReadPolicyAdapter implements LoadMapFamilyLocationReadPolicyPort {

	private final GetFamilyLocationReadPolicyUseCase memberPolicy;

	@Override
	public Policy load() {
		var policy = memberPolicy.get();
		return new Policy(policy.accountBased(), policy.consentVersion(), policy.verifiedHistorySince());
	}
}
