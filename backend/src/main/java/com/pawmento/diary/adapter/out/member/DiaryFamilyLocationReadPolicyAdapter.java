package com.pawmento.diary.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.diary.application.port.out.LoadDiaryFamilyLocationReadPolicyPort;
import com.pawmento.member.application.port.in.GetFamilyLocationReadPolicyUseCase;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class DiaryFamilyLocationReadPolicyAdapter implements LoadDiaryFamilyLocationReadPolicyPort {

	private final GetFamilyLocationReadPolicyUseCase memberPolicy;

	@Override
	public Policy load() {
		var policy = memberPolicy.get();
		return new Policy(policy.accountBased(), policy.consentVersion(), policy.verifiedHistorySince());
	}
}
