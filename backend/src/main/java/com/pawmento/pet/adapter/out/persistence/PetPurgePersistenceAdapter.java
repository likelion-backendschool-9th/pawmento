package com.pawmento.pet.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.pawmento.pet.application.port.out.PurgePetPort;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;

// 하드 삭제(#155-R6)용으로 반려동물 행을 쿼리로 잠그고 지운다. 엔티티로 읽지 않는다
@Component
@RequiredArgsConstructor
class PetPurgePersistenceAdapter implements PurgePetPort {

	private final EntityManager em;
	private final PetSelectionJpaRepository petSelections;

	@Override
	public Optional<Target> lockForPurge(Long petId) {
		List<?> rows = em.createNativeQuery(
				"select owner_member_id, profile_photo_asset_id from pets where id = :id for update")
				.setParameter("id", petId)
				.getResultList();
		if (rows.isEmpty()) {
			return Optional.empty();
		}
		Object[] row = (Object[]) rows.get(0);
		return Optional.of(new Target(toLong(row[0]), toLong(row[1])));
	}

	@Override
	public void delete(Long petId) {
		petSelections.clearPet(petId);
		em.createNativeQuery("delete from pets where id = :id")
				.setParameter("id", petId)
				.executeUpdate();
	}

	private static Long toLong(Object value) {
		return value == null ? null : ((Number) value).longValue();
	}

}
