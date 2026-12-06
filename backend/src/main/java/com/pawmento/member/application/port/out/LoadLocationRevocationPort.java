package com.pawmento.member.application.port.out;

import java.util.Optional;
import java.util.UUID;

import com.pawmento.member.domain.LocationRevocationStatus;

// 회원 행을 잠근 뒤 부른다. 한 회원의 동의·철회는 그 잠금으로 줄을 선다 (#774)
public interface LoadLocationRevocationPort {

	Optional<LocationRevocationJob> findByKey(Long memberId, UUID idempotencyKey);

	Optional<LocationRevocationJob> findByRevision(Long memberId, long expectedRevision);

	// 가장 최근 작업의 상태. 작업이 없으면 NONE
	LocationRevocationStatus latestStatus(Long memberId);
}
