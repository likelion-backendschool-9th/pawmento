package com.pawmento.member.application.port.in;

import com.pawmento.member.domain.LocationRevocationStatus;

// ACCEPTED: 이 철회 작업을 받아들였다(재시도면 원래 작업). STALE_CONSENT_REVISION: 예상 세대가 지금 세대와 달라 아무것도 바꾸지 않았다.
// 핵심 계층은 HTTP를 모른다. 웹 계층이 STALE을 412로 바꾼다 (#597 공통 회원 동의와 API 경계)
public record RevokeAllLocationConsentResult(Outcome outcome, Long revocationId, LocationRevocationStatus status) {

	public enum Outcome {
		ACCEPTED,
		STALE_CONSENT_REVISION
	}

	public static RevokeAllLocationConsentResult accepted(Long revocationId, LocationRevocationStatus status) {
		return new RevokeAllLocationConsentResult(Outcome.ACCEPTED, revocationId, status);
	}

	public static RevokeAllLocationConsentResult stale() {
		return new RevokeAllLocationConsentResult(Outcome.STALE_CONSENT_REVISION, null, null);
	}
}
