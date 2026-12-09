package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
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

	private final MemberJpaRepository memberJpaRepository;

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
	public Optional<LocationRevocationJob> findById(Long revocationId) {
		return jpaRepository.findById(revocationId).map(LocationRevocationJpaEntity::toJob);
	}

	@Override
	public List<LocationRevocationJob> findAllByIds(Collection<Long> revocationIds) {
		return jpaRepository.findAllById(revocationIds).stream().map(LocationRevocationJpaEntity::toJob).toList();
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

	// 회원 행을 먼저 공유 잠금으로 읽는다(회원 → 반려동물·자산 순서). 재동의는 회원 행을 배타 잠금하므로 이 트랜잭션이 끝날 때까지 기다린다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean lockStillProcessing(Long memberId, Long revocationId) {
		if (memberJpaRepository.findForShare(memberId).isEmpty()) {
			return false;
		}
		return jpaRepository.findById(revocationId)
				.map(job -> job.getMemberId().equals(memberId) && job.getStatus() == LocationRevocationStatus.PROCESSING)
				.orElse(false);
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
