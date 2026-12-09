package com.pawmento.map.adapter.out.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.exception.WalkPersistenceUnavailableException;
import com.pawmento.map.application.port.out.DeleteWalksPort;
import com.pawmento.map.application.port.out.LoadWalkPointsPort;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.LockPetWalksPort;
import com.pawmento.map.application.port.out.SaveWalkPointsPort;
import com.pawmento.map.application.port.out.SaveWalkPort;
import com.pawmento.map.application.port.out.WalkOwnership;
import com.pawmento.map.domain.Walk;
import com.pawmento.map.domain.WalkPoint;

import jakarta.persistence.EntityManager;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class WalkPersistenceAdapter
		implements SaveWalkPort, LoadWalkPort, SaveWalkPointsPort, LoadWalkPointsPort, LockPetWalksPort,
		DeleteWalksPort {

	// 다른 용도의 advisory lock과 키가 겹치지 않도록 산책 전용 값을 더한다
	private static final long WALK_LOCK_NAMESPACE = 7_300_000_000_000L;

	private final WalkJpaRepository walkJpaRepository;
	private final WalkPointJpaRepository walkPointJpaRepository;
	private final EntityManager entityManager;

	@Override
	public Long save(Walk walk) {
		return execute(() -> {
			if (walk.getId() == null) {
				return walkJpaRepository.save(WalkJpaEntity.from(walk)).getId();
			}
			WalkJpaEntity entity = walkJpaRepository.findById(walk.getId())
				.orElseThrow(() -> new IllegalStateException("저장된 산책을 찾을 수 없습니다. id=" + walk.getId()));
			// 다른 산책의 id로 덮어쓰는 일을 막는다
			if (!entity.hasSameIdentity(walk)) {
				throw new IllegalStateException("저장된 산책과 반려동물·작성자·시작 시각이 다릅니다. id=" + walk.getId());
			}
			entity.updateState(walk);
			return walkJpaRepository.save(entity).getId();
		});
	}

	@Override
	public Optional<Walk> loadById(Long walkId) {
		return execute(() -> walkJpaRepository.findById(walkId).map(WalkJpaEntity::toDomain));
	}

	@Override
	public Optional<WalkOwnership> loadOwnership(Long walkId) {
		return execute(() -> walkJpaRepository.findOwnershipById(walkId)
			.map(view -> new WalkOwnership(view.getPetId(), view.getCreatedBy())));
	}

	// 같은 트랜잭션에서 이미 읽은 엔티티가 영속성 컨텍스트에 남아 있으면 잠금 조회가 그 오래된 상태를 그대로 돌려준다.
	// 잠근 뒤에 행을 다시 읽어, 그사이 다른 트랜잭션이 커밋한 끝난 시각과 마지막 활동 시각을 반영한다
	@Override
	public Optional<Walk> loadByIdForUpdate(Long walkId) {
		return execute(() -> walkJpaRepository.findForUpdate(walkId).map(entity -> {
			entityManager.refresh(entity);
			return entity.toDomain();
		}));
	}

	@Override
	public List<Walk> loadStartedBetween(Long createdBy, Long petId, Instant from, Instant to) {
		if (createdBy == null || petId == null || from == null || to == null) {
			throw new IllegalArgumentException("회원, 반려동물, 기간이 필요합니다.");
		}
		return execute(() -> walkJpaRepository.findStartedBetween(createdBy, petId, from, to)
			.stream()
			.map(WalkJpaEntity::toDomain)
			.toList());
	}

	@Override
	public Optional<Walk> loadOpenWalkActiveSince(Long createdBy, Long petId, Instant activeSince) {
		if (createdBy == null || petId == null || activeSince == null) {
			throw new IllegalArgumentException("회원, 반려동물, 기준 시각이 필요합니다.");
		}
		return execute(() -> walkJpaRepository
			.findCurrent(createdBy, petId, activeSince, activeSince.plus(Walk.INTERRUPTED_AFTER).minus(Walk.PAUSE_EXPIRES_AFTER))
			.map(WalkJpaEntity::toDomain));
	}

	@Override
	public boolean existsOpenWalkActiveSince(Long petId, Instant activeSince) {
		return execute(() -> walkJpaRepository
			.existsCurrent(petId, activeSince, activeSince.plus(Walk.INTERRUPTED_AFTER).minus(Walk.PAUSE_EXPIRES_AFTER)));
	}

	@Override
	public int insertIfAbsent(List<WalkPoint> points) {
		return execute(() -> {
			int inserted = 0;
			for (WalkPoint point : points) {
				inserted += walkPointJpaRepository.insertIfAbsent(point.getWalkId(), point.getLatitude(),
						point.getLongitude(), point.getRecordedAt(), point.isBreakBefore());
			}
			return inserted;
		});
	}

	@Override
	public List<WalkPoint> loadByWalkId(Long walkId) {
		return execute(() -> walkPointJpaRepository.findByWalkIdOrderByRecordedAtAsc(walkId)
			.stream()
			.map(WalkPointJpaEntity::toDomain)
			.toList());
	}

	@Override
	public Map<Long, List<WalkPoint>> loadByWalkIds(Collection<Long> walkIds) {
		if (walkIds.isEmpty()) {
			return Map.of();
		}
		return execute(() -> {
			Map<Long, List<WalkPoint>> grouped = new LinkedHashMap<>();
			walkIds.forEach(id -> grouped.put(id, new ArrayList<>()));
			walkPointJpaRepository.findByWalkIdInOrderByWalkIdAscRecordedAtAsc(walkIds)
				.forEach(entity -> grouped.get(entity.getWalkId()).add(entity.toDomain()));
			return grouped;
		});
	}

	@Override
	public long countByWalkId(Long walkId) {
		return execute(() -> walkPointJpaRepository.countByWalkId(walkId));
	}

	// 반려동물 단위로 잠근다. 트랜잭션이 끝나면 자동으로 풀리므로 호출하는 쪽에 트랜잭션이 있어야 한다.
	// 잠금 호출이 실패하면 기술 예외를 서비스까지 올리지 않고 응용 예외로 바꾼다
	@Override
	public void lock(Long petId) {
		execute(() -> entityManager
			.createNativeQuery("select 1 from (select pg_advisory_xact_lock(cast(:key as bigint))) as locked",
					Integer.class)
			.setParameter("key", WALK_LOCK_NAMESPACE + petId)
			.getSingleResult());
	}

	@Override
	public List<Long> loadIdsCreatedBy(Long createdBy, long afterId, int limit) {
		return execute(() -> {
			List<?> ids = entityManager
				.createNativeQuery("select id from walks where created_by = :createdBy and id > :afterId order by id limit :limit")
				.setParameter("createdBy", createdBy)
				.setParameter("afterId", afterId)
				.setParameter("limit", limit)
				.getResultList();
			return ids.stream().map(id -> ((Number) id).longValue()).toList();
		});
	}

	@Override
	public void deleteWrittenBy(Long memberId) {
		execute(() -> {
			// 산책 행을 먼저 잠근다. 이미 인증을 통과한 좌표 저장(산책 행 잠금 → 좌표 넣기)이 끝나기를 기다려,
			// 좌표를 지운 뒤 새 좌표가 들어오는 틈을 없앤다. 반려동물 잠금은 잡지 않아 저장과 잠금 순서가 엇갈리지 않는다 (#544 리뷰)
			entityManager.createNativeQuery("select id from walks where created_by = :memberId order by id for update")
				.setParameter("memberId", memberId)
				.getResultList();
			entityManager.createNativeQuery(
					"delete from walk_points where walk_id in (select id from walks where created_by = :memberId)")
				.setParameter("memberId", memberId)
				.executeUpdate();
			entityManager.createNativeQuery(
					"delete from walk_pause_intervals where walk_id in (select id from walks where created_by = :memberId)")
				.setParameter("memberId", memberId)
				.executeUpdate();
			return entityManager.createNativeQuery("delete from walks where created_by = :memberId")
				.setParameter("memberId", memberId)
				.executeUpdate();
		});
	}

	@Override
	public void deleteOfPet(Long petId) {
		execute(() -> {
			// deleteWrittenBy와 같은 이유로 산책 행을 먼저 잠근다 (#544 리뷰)
			entityManager.createNativeQuery("select id from walks where pet_id = :petId order by id for update")
				.setParameter("petId", petId)
				.getResultList();
			entityManager.createNativeQuery(
					"delete from walk_points where walk_id in (select id from walks where pet_id = :petId)")
				.setParameter("petId", petId)
				.executeUpdate();
			entityManager.createNativeQuery(
					"delete from walk_pause_intervals where walk_id in (select id from walks where pet_id = :petId)")
				.setParameter("petId", petId)
				.executeUpdate();
			return entityManager.createNativeQuery("delete from walks where pet_id = :petId")
				.setParameter("petId", petId)
				.executeUpdate();
		});
	}

	@Override
	public void deleteById(Long walkId) {
		execute(() -> {
			// 좌표 → 일시정지 구간 → 산책 순서로 지운다. 활동(사진 포함)은 외래 키 ON DELETE CASCADE로 함께 지워진다
			entityManager.createNativeQuery("delete from walk_points where walk_id = :walkId")
				.setParameter("walkId", walkId)
				.executeUpdate();
			entityManager.createNativeQuery("delete from walk_pause_intervals where walk_id = :walkId")
				.setParameter("walkId", walkId)
				.executeUpdate();
			return entityManager.createNativeQuery("delete from walks where id = :walkId")
				.setParameter("walkId", walkId)
				.executeUpdate();
		});
	}

	// 이 어댑터의 모든 저장소 호출은 같은 응용 예외로 바꾼다
	private static <T> T execute(Supplier<T> action) {
		return MapPersistenceOperations.execute(action, WalkPersistenceUnavailableException::new);
	}

}
