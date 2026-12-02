package com.pawmento.map.application.service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.Place;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.PlaceRegionAggregation;
import com.pawmento.map.domain.PlaceRegionMapping;

/** 집계와 미분류 목록에서 같은 경계 버전과 장소 좌표를 사용한다. */
final class PlaceRegionReadModel {

	private PlaceRegionReadModel() {
	}

	record Assignment(String boundaryVersion, double latitude, double longitude, PlaceRegionMapping mapping) {
	}

	record AreaSnapshot(String boundaryVersion, List<Place> candidates, Map<Long, Assignment> assignments) {

		PlaceRegionAggregation.Result aggregate(Set<PlaceCategory> categories, PlaceRegionMapping.Level level) {
			return PlaceRegionAggregation.aggregate(candidates, categories, codeAt(level));
		}

		PlaceRegionAggregation.UnclassifiedPage unclassified(MapArea area, Set<PlaceCategory> categories,
				PlaceRegionMapping.Level level, int offset, int limit) {
			return PlaceRegionAggregation.unclassifiedPage(candidates, area, categories, codeAt(level), offset, limit);
		}

		private Function<Place, String> codeAt(PlaceRegionMapping.Level level) {
			return place -> {
				Assignment assignment = assignments.get(place.id());
				if (assignment == null || !boundaryVersion.equals(assignment.boundaryVersion())
						|| place.latitude() != assignment.latitude() || place.longitude() != assignment.longitude()) {
					return null;
				}
				return assignment.mapping().codeFor(level);
			};
		}

	}

}
