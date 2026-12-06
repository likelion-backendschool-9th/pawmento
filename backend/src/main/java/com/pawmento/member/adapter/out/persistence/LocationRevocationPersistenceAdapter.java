package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;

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

	// 바로 flush해 유니크 제약 위반이 이 트랜잭션 안에서 드러나게 한다
	@Override
	public LocationRevocationJob create(Long memberId, UUID idempotencyKey, long expectedRevision,
			long mediaUpperAssetId, Instant now) {
		return jpaRepository
				.saveAndFlush(LocationRevocationJpaEntity.processing(memberId, idempotencyKey, expectedRevision,
						mediaUpperAssetId, now))
				.toJob();
	}
}
