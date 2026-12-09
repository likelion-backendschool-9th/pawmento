package com.pawmento.member.application.port.in;

import java.time.Instant;

import com.pawmento.member.domain.LocationRevocationStatus;

// consented: 지금 버전의 위치정보 이용약관에 동의했는지. currentVersion: 지금 위치정보 이용약관 버전
// revision: 위치 동의 세대. 위치를 쓰는 쪽이 기억해 두었다가 저장 직전에 같은지 확인한다 (#774)
// revocationStatus: 가장 최근 전체 철회 작업의 상태. PROCESSING이면 철회 대상 위치를 보여 주지 않는다 (#597 경합 5)
// lastRevokedAt/lastRevokedRevision: 확인된 마지막 실제 철회. 기존 기록이나 철회 이력이 없으면 null이다 (#1049).
public record GetLocationConsentResult(boolean consented, int currentVersion, long revision,
		LocationRevocationStatus revocationStatus, Instant lastRevokedAt, Long lastRevokedRevision) {
}
