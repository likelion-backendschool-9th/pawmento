package com.pawmento.member.application.port.in;

// 다른 도메인(map·diary·media)이 위치를 저장하기 전에 묻는다. 지금 버전에 동의하지 않았으면
// LocationConsentRequiredException(403 LOCATION_CONSENT_REQUIRED)을 던진다 (#506-S15, 작업 순서 8)
public interface CheckLocationConsentUseCase {

	void requireConsent(Long memberId);

}
