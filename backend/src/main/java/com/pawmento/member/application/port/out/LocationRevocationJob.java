package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.LocationRevocationStatus;

// 저장된 전체 철회 작업 (#774). 처리기는 회원과 사진 파기 상한으로 지울 범위를 정한다 (#775)
public record LocationRevocationJob(Long id, Long memberId, long expectedRevision, LocationRevocationStatus status,
		long mediaUpperAssetId) {
}
