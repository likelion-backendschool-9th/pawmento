package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.port.in.GetFamilyLocationReadPolicyUseCase;
import com.pawmento.member.application.port.out.LoadFamilyLocationReadSettingsPort;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetFamilyLocationReadPolicyService implements GetFamilyLocationReadPolicyUseCase {

	private final LoadFamilyLocationReadSettingsPort settings;

	@Override
	public Policy get() {
		int approved = settings.approvedConsentVersion();
		int current = ConsentPolicy.itemVersion(ConsentItem.LOCATION);
		// 승인한 버전이 옛 버전이면 계정 제공 모드에서 위치를 숨긴다.
		return new Policy(approved > 0, approved == current ? approved : 0, settings.verifiedHistorySince());
	}
}
