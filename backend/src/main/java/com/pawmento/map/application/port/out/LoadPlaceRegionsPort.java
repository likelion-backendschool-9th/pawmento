package com.pawmento.map.application.port.out;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.Place;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.PlaceRegionMapping;

/** 현재 공개된 경계 버전의 장소 매핑을 한 번에 읽는다. */
public interface LoadPlaceRegionsPort {

	Optional<Snapshot> loadActive(MapArea area, Set<PlaceCategory> categories);

	Map<String, String> loadNames(String boundaryVersion, Set<String> codes);

	record Snapshot(String boundaryVersion, List<Place> candidates, Map<Long, Assignment> assignments) {
	}

	record Assignment(double latitude, double longitude, PlaceRegionMapping mapping) {
	}

}
