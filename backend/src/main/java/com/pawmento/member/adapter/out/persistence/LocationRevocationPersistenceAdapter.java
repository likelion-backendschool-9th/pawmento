package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LocationRevocationJob;
import com.pawmento.member.application.port.out.SaveLocationRevocationPort;
import com.pawmento.member.domain.LocationRevocationStatus;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class LocationRevocationPersistenceAdapter implements LoadLocationRevocationPort, SaveLocationRevocationPort {

	private final LocationRevocationJpaRepository jpaRepository;

	@Override
	public Optional<LocationRevocationJob> findByKey(Long memberId, UUID idempotencyKey) {
		return jpaRepository.findByMemberIdAndIdempotencyKey(memberId, idempotencyKey)
				.map(LocationRevocationJpaEntity::toJob);
	}

	@Override
	public Optional<LocationRevocationJob> findByRevision(Long memberId, long expectedRevision) {
		return jpaRepository.findByMemberIdAndExpectedRevision(memberId, expectedRevision)
				.map(LocationRevocationJpaEntity::toJob);
	}

	@Override
	public LocationRevocationStatus latestStatus(Long memberId) {
		return jpaRepository.findFirstByMemberIdOrderByIdDesc(memberId)
				.map(LocationRevocationJpaEntity::getStatus)
				.orElse(LocationRevocationStatus.NONE);
	}

	@Override
	public List<LocationRevocationJob> findProcessingAfter(long afterId, int limit) {
		return jpaRepository
				.findByStatusAndIdGreaterThanOrderByIdAsc(LocationRevocationStatus.PROCESSING, afterId, Limit.of(limit))
				.stream()
				.map(LocationRevocationJpaEntity::toJob)
				.toList();
	}

	// 바로 flush해 유니크 제약 위반이 이 트랜잭션 안에서 드러나게 한다
	@Override
	public LocationRevocationJob create(Long memberId, UUID idempotencyKey, long expectedRevision,
			long mediaUpperAssetId, Instant now) {
		return jpaRepository
				.saveAndFlush(LocationRevocationJpaEntity.processing(memberId, idempotencyKey, expectedRevision,
						mediaUpperAssetId, now))
				.toJob();
	}

	// 처리기는 트랜잭션 없이 부르므로 여기서 짧은 트랜잭션을 연다
	@Override
	@Transactional
	public void complete(Long revocationId, Instant now) {
		jpaRepository.complete(revocationId, LocationRevocationStatus.PROCESSING, LocationRevocationStatus.COMPLETED,
				now);
	}
}
