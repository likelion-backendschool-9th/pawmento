package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.LocationRevocationStatus;

// 저장된 전체 철회 작업 (#774)
public record LocationRevocationJob(Long id, long expectedRevision, LocationRevocationStatus status,
		long mediaUpperAssetId) {
}
