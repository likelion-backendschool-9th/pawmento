package com.pawmento.member.application.port.in;

// 다른 도메인(map·diary·media)이 위치를 저장하기 전에 묻는다. 지금 버전에 동의하지 않았으면
// LocationConsentRequiredException(403 LOCATION_CONSENT_REQUIRED)을 던진다 (#506-S15, 작업 순서 8)
public interface CheckLocationConsentUseCase {

	void requireConsent(Long memberId);

	// 회원 위치 게이트 안, 위치를 저장하는 트랜잭션에서 부른다. 처음 읽은 세대와 지금 세대가 다르면(중간에 철회·재동의)
	// LocationConsentChangedException(409), 동의가 없으면 LocationConsentRequiredException(403)이다 (#597 경합 1·3, #774)
	void requireConsent(Long memberId, long expectedRevision);

}
