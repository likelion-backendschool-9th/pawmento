package com.pawmento.map.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.out.RequireLocationConsentPort;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;

import lombok.RequiredArgsConstructor;

/**
 * 위치정보 동의 확인을 member 도메인에 맡긴다. member의 입력 포트만 부르고 member의 도메인·저장소는 쓰지 않는다.
 * 동의하지 않았으면 member가 던지는 예외가 그대로 올라간다(403 LOCATION_CONSENT_REQUIRED).
 */
@Component
@RequiredArgsConstructor
class LocationConsentAdapter implements RequireLocationConsentPort {

	private final CheckLocationConsentUseCase checkLocationConsentUseCase;

	@Override
	public void requireConsent(Long memberId) {
		checkLocationConsentUseCase.requireConsent(memberId);
	}

}
