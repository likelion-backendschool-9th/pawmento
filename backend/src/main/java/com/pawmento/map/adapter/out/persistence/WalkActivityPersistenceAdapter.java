package com.pawmento.map.adapter.out.persistence;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.pawmento.map.application.exception.WalkPersistenceUnavailableException;
import com.pawmento.map.application.port.in.WalkActivityUseCase.Activity;
import com.pawmento.map.application.port.out.WalkActivityStore;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class WalkActivityPersistenceAdapter implements WalkActivityStore {
	private final EntityManager entityManager;

	@Override
	public List<Activity> listActivities(Long walkId) {
		return MapPersistenceOperations.execute(() -> entityManager
				.createQuery("select a from WalkActivityJpaEntity a where a.walk.id = :walkId order by a.recordedAt, a.id",
						WalkActivityJpaEntity.class)
				.setParameter("walkId", walkId)
				.getResultList().stream().map(WalkActivityJpaEntity::toActivity).toList(),
				WalkPersistenceUnavailableException::new);
	}

	@Override
	public void insertActivity(Long walkId, Activity activity) {
		MapPersistenceOperations.execute(() -> {
			entityManager.persist(new WalkActivityJpaEntity(entityManager.getReference(WalkJpaEntity.class, walkId), activity));
			entityManager.flush();
			return null;
		}, WalkPersistenceUnavailableException::new);
	}
}
