package com.pawmento.map.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

interface WalkJpaRepository extends JpaRepository<WalkJpaEntity, Long> {

	// 엔티티를 영속성 컨텍스트에 올리지 않고 바뀌지 않는 값만 읽는다
	interface OwnershipView {

		Long getPetId();

		Long getCreatedBy();

	}

	@Query("select w.petId as petId, w.createdBy as createdBy from WalkJpaEntity w where w.id = :id")
	Optional<OwnershipView> findOwnershipById(@Param("id") Long id);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select w from WalkJpaEntity w where w.id = :id")
	Optional<WalkJpaEntity> findForUpdate(@Param("id") Long id);

	// 인덱스(created_by, pet_id, started_at)의 앞쪽 두 칸은 같음 비교, 시작 시각은 범위 비교로 쓴다
	@Query("""
			select w from WalkJpaEntity w
			where w.createdBy = :createdBy and w.petId = :petId
			  and w.startedAt >= :from and w.startedAt < :to
			order by w.startedAt, w.id
			""")
	List<WalkJpaEntity> findStartedBetween(@Param("createdBy") Long createdBy, @Param("petId") Long petId,
			@Param("from") Instant from, @Param("to") Instant to);

	@Query("""
			select w from WalkJpaEntity w where w.createdBy = :createdBy and w.petId = :petId
			  and w.endedAt is null
			  and ((w.pausedAt is null and w.lastActivityAt >= :activeSince) or w.pausedAt > :pausedSince)
			order by w.startedAt desc, w.id desc limit 1
			""")
	Optional<WalkJpaEntity> findCurrent(Long createdBy, Long petId, Instant activeSince, Instant pausedSince);

	@Query("""
			select count(w) > 0 from WalkJpaEntity w where w.petId = :petId and w.endedAt is null
			  and ((w.pausedAt is null and w.lastActivityAt >= :activeSince) or w.pausedAt > :pausedSince)
			""")
	boolean existsCurrent(Long petId, Instant activeSince, Instant pausedSince);

}
