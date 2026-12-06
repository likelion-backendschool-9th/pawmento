package com.pawmento.member.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

interface LocationRevocationJpaRepository extends JpaRepository<LocationRevocationJpaEntity, Long> {

	Optional<LocationRevocationJpaEntity> findByMemberIdAndIdempotencyKey(Long memberId, UUID idempotencyKey);

	Optional<LocationRevocationJpaEntity> findByMemberIdAndExpectedRevision(Long memberId, long expectedRevision);

	Optional<LocationRevocationJpaEntity> findFirstByMemberIdOrderByIdDesc(Long memberId);
}
