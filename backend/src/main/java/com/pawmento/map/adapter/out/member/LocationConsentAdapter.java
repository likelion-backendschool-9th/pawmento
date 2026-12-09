package com.pawmento.map.adapter.out.member;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.out.RequireLocationConsentPort;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;

/**
 * 위치정보 동의 확인을 member 도메인에 맡긴다. member의 입력 포트만 부르고 member의 도메인·저장소는 쓰지 않는다.
 * 동의하지 않았으면 member가 던지는 예외가 그대로 올라간다(403 LOCATION_CONSENT_REQUIRED).
 * 설정 pawmento.location.consent-gate.enabled(기본 false)가 켜졌을 때만 확인한다. map·diary가 같은 값을 읽는다(#678). 기존 회원 대부분이 아직
 * 위치 동의가 없어, 산책 화면의 동의 시트(#506 8-2)가 배포된 뒤 켠다. 꺼져 있으면 회원 행도 잠그지 않는다 (#621 리뷰)
 */
@Component
class LocationConsentAdapter implements RequireLocationConsentPort {

	private final CheckLocationConsentUseCase checkLocationConsentUseCase;

	private final boolean enabled;

	LocationConsentAdapter(CheckLocationConsentUseCase checkLocationConsentUseCase,
			@Value("${pawmento.location.consent-gate.enabled:false}") boolean enabled) {
		this.checkLocationConsentUseCase = checkLocationConsentUseCase;
		this.enabled = enabled;
	}

	@Override
	public boolean enabled() {
		return enabled;
	}

	@Override
	public void requireConsent(Long memberId) {
		if (!enabled()) {
			return;
		}
		checkLocationConsentUseCase.requireConsent(memberId);
	}

}
