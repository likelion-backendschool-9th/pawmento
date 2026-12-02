package com.pawmento.map.adapter.out.persistence;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

import com.pawmento.map.application.port.out.LoadPlaceRegionsPort;
import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.Place;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.PlaceRegionMapping;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;

@Repository
class PlaceRegionQueryJpaAdapter implements LoadPlaceRegionsPort {

	private final EntityManager entityManager;

	@Override
	public Map<String, String> loadNames(String version, Set<String> codes) {
		if (codes.isEmpty()) {
			return Map.of();
		}
		Map<String, String> names = new HashMap<>();
		entityManager.createQuery("""
				select n.code, n.name from PlaceRegionNameJpaEntity n
				where n.boundaryVersion = :version and n.code in :codes
				""", Tuple.class)
			.setParameter("version", version)
			.setParameter("codes", codes)
			.getResultList()
			.forEach(row -> names.put(row.get(0, String.class), row.get(1, String.class)));
		return names;
	}

	private final String boundaryVersion;

	PlaceRegionQueryJpaAdapter(EntityManager entityManager,
			@Value("${pawmento.map.regions.boundary-version:}") String boundaryVersion) {
		this.entityManager = entityManager;
		this.boundaryVersion = boundaryVersion.strip();
	}

	@Override
	public Optional<Snapshot> loadActive(MapArea area, Set<PlaceCategory> categories) {
		if (boundaryVersion.isEmpty()
				|| entityManager.find(PublishedPlaceBoundaryJpaEntity.class, boundaryVersion) == null) {
			return Optional.empty();
		}
		Map<Long, Assignment> assignments = new HashMap<>();
		List<Tuple> rows = entityManager.createQuery("""
				select p, a.provinceCode, a.districtCode, a.neighborhoodCode
				from PlaceJpaEntity p left join PlaceRegionAssignmentJpaEntity a
				  on a.placeId = p.id and a.boundaryVersion = :version
				  and a.latitude = p.latitude and a.longitude = p.longitude
				where p.category in :categories
				  and p.latitude between :minLatitude and :maxLatitude
				  and p.longitude between :minLongitude and :maxLongitude
				""", Tuple.class)
			.setParameter("version", boundaryVersion)
			.setParameter("categories", categories)
			.setParameter("minLatitude", area.getMinLatitude())
			.setParameter("maxLatitude", area.getMaxLatitude())
			.setParameter("minLongitude", area.getMinLongitude())
			.setParameter("maxLongitude", area.getMaxLongitude())
			.getResultList();
		List<Place> candidates = new ArrayList<>(rows.size());
		for (Tuple row : rows) {
			Place place = row.get(0, PlaceJpaEntity.class).toDomain();
			candidates.add(place);
			String districtCode = row.get(2, String.class);
			if (districtCode != null) {
				String neighborhood = row.get(3, String.class);
				// 법정 읍·면·동 코드의 앞 다섯 자리는 시·군·구 코드다.
				if (neighborhood != null && !neighborhood.startsWith(districtCode)) {
					neighborhood = null;
				}
				PlaceRegionMapping mapping = new PlaceRegionMapping(row.get(1, String.class), districtCode,
						neighborhood);
				assignments.put(place.id(), new Assignment(place.latitude(), place.longitude(), mapping));
			}
		}
		return Optional.of(new Snapshot(boundaryVersion, candidates, assignments));
	}

}
