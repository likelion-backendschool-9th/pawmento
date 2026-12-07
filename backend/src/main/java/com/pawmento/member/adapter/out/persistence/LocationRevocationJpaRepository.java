package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.member.domain.LocationRevocationStatus;

interface LocationRevocationJpaRepository extends JpaRepository<LocationRevocationJpaEntity, Long> {

	Optional<LocationRevocationJpaEntity> findByMemberIdAndIdempotencyKey(Long memberId, UUID idempotencyKey);

	Optional<LocationRevocationJpaEntity> findByMemberIdAndExpectedRevision(Long memberId, long expectedRevision);

	Optional<LocationRevocationJpaEntity> findFirstByMemberIdOrderByIdDesc(Long memberId);

	List<LocationRevocationJpaEntity> findByStatusAndIdGreaterThanOrderByIdAsc(LocationRevocationStatus status,
			Long afterId, Limit limit);

	@Modifying
	@Query("""
			update LocationRevocationJpaEntity j set j.status = :completed, j.completedAt = :now
			where j.id = :id and j.status = :processing""")
	int complete(@Param("id") Long id, @Param("processing") LocationRevocationStatus processing,
			@Param("completed") LocationRevocationStatus completed, @Param("now") Instant now);
}
