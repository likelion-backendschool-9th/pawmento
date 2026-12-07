package com.pawmento.map.adapter.out.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.pawmento.map.application.exception.WalkPersistenceUnavailableException;
import com.pawmento.map.application.port.in.WalkActivityUseCase.Activity;
import com.pawmento.map.application.port.in.WalkActivityUseCase.Kind;
import java.time.Instant;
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
				.createQuery("""
                    select a.clientId, a.kind, a.latitude, a.longitude, a.recordedAt,
                           case when a.photo is null then false else true end
                    from WalkActivityJpaEntity a where a.walk.id = :walkId order by a.recordedAt, a.id
                    """, Object[].class)
				.setParameter("walkId", walkId)
				.getResultList().stream().map(row -> new Activity((UUID) row[0], (Kind) row[1],
						(double) row[2], (double) row[3], (Instant) row[4], (boolean) row[5])).toList(),
				WalkPersistenceUnavailableException::new);
	}

	@Override
	public void insertActivity(Long walkId, Activity activity, byte[] photo) {
		MapPersistenceOperations.execute(() -> {
			entityManager.persist(new WalkActivityJpaEntity(entityManager.getReference(WalkJpaEntity.class, walkId), activity, photo));
			entityManager.flush();
			return null;
		}, WalkPersistenceUnavailableException::new);
	}
    @Override
    public byte[] loadPhoto(Long walkId, UUID activityId) {
        return MapPersistenceOperations.execute(() -> entityManager.createQuery("""
                select a.photo from WalkActivityJpaEntity a
                where a.walk.id = :walkId and a.clientId = :activityId and a.photo is not null
                """, byte[].class)
                .setParameter("walkId", walkId)
                .setParameter("activityId", activityId)
                .getResultStream().findFirst().orElse(null), WalkPersistenceUnavailableException::new);
    }
}
