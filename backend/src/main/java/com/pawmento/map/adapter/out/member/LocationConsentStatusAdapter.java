package com.pawmento.map.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.out.HasLocationConsentPort;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;

import lombok.RequiredArgsConstructor;

// 동의 여부를 member의 입력 포트로 읽는다. 전체 철회가 파기 중이면 동의가 없는 것으로 본다 (#597 경합 5)
@Component
@RequiredArgsConstructor
class LocationConsentStatusAdapter implements HasLocationConsentPort {

	private final GetLocationConsentUseCase getLocationConsentUseCase;

	@Override
	public boolean hasConsent(Long memberId) {
		var consent = getLocationConsentUseCase.get(new GetLocationConsentQuery(memberId));
		return consent.consented() && !"PROCESSING".equals(consent.revocationStatus().name());
	}

}
