package com.pawmento.member.application.port.out;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.pawmento.member.domain.LocationRevocationStatus;

// 회원 행을 잠근 뒤 부른다. 한 회원의 동의·철회는 그 잠금으로 줄을 선다 (#774)
public interface LoadLocationRevocationPort {

	Optional<LocationRevocationJob> findByKey(Long memberId, UUID idempotencyKey);

	Optional<LocationRevocationJob> findByRevision(Long memberId, long expectedRevision);

	// 문의 철회 기록이 가리키는 작업의 지금 상태를 읽는다 (#956-R6)
	Optional<LocationRevocationJob> findById(Long revocationId);

	// 받은 ID의 작업을 읽는다. 지금은 관리자 문의 상세·답변이 작업 ID 하나로 부른다. 없는 ID는 빠진다 (#1019-R1)
	List<LocationRevocationJob> findAllByIds(Collection<Long> revocationIds);

	// 가장 최근 작업의 상태. 작업이 없으면 NONE
	LocationRevocationStatus latestStatus(Long memberId);

	// 처리기용. afterId보다 큰 PROCESSING 작업을 id 오름차순으로 limit개까지 읽는다. 회원 행을 잠그지 않는다 (#775)
	List<LocationRevocationJob> findProcessingAfter(long afterId, int limit);

	// 처리기의 파기 트랜잭션 안에서 부른다. 회원 행을 공유 잠금으로 읽고 그 작업이 아직 PROCESSING인지 본다
	boolean lockStillProcessing(Long memberId, Long revocationId);
}
