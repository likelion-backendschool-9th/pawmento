package com.pawmento.map.application.port.out;

public interface RequireLocationConsentPort {

	/**
	 * 요청한 회원이 위치정보 이용약관의 지금 버전에 동의했는지 확인한다. 동의하지 않았으면 예외를 던진다(403 LOCATION_CONSENT_REQUIRED).
	 * 동의 여부는 member 도메인이 판단하고, 지도는 그 결과만 받는다. 산책·좌표 저장과 같은 트랜잭션에서 불러야 한다.
	 * 확인한 회원 행이 이 트랜잭션이 끝날 때까지 잠겨, 그 사이 철회가 저장보다 먼저 끝나지 않는다 (#506-S15)
	 */
	void requireConsent(Long memberId);

	// 동의 확인 스위치(pawmento.location.consent-gate.enabled)가 켜져 있는지. 꺼져 있으면 requireConsent가 아무것도 확인하지 않는다.
	// 위치 동의 전체 철회 작업은 이 값이 꺼져 있으면 산책 파기를 끝났다고 보지 않는다 (#775 리뷰)
	boolean enabled();

}
