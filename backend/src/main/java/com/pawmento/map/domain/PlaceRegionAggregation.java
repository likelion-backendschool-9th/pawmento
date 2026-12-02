package com.pawmento.map.domain;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/** 현재 지도 범위의 장소를 기존 중복 제거 규칙으로 집계한다. */
public final class PlaceRegionAggregation {

	private PlaceRegionAggregation() {
	}

	public record Result(List<Group> regions, Map<PlaceCategory, Integer> unclassified) {
	}

	public record Group(String code, double latitude, double longitude, MapArea bounds,
			Map<PlaceCategory, Integer> counts) {
	}

	public record UnclassifiedPage(List<Place> places, int total) {
	}

	/** Deduplicate the whole area before selecting places without an assigned region. */
	public static UnclassifiedPage unclassifiedPage(List<Place> candidates, MapArea area,
			Set<PlaceCategory> categories, Function<Place, String> regionCode, int offset, int limit) {
		if (offset < 0 || limit <= 0) {
			throw new IllegalArgumentException("Invalid page offset or limit");
		}
		List<Place> unclassified = PlaceSelection.eligibleInArea(candidates, categories)
			.stream()
			.filter(place -> regionCode.apply(place) == null)
			.toList();
		int total = unclassified.size();
		if (offset >= total) {
			return new UnclassifiedPage(List.of(), total);
		}
		List<Place> sorted = PlaceSelection.sortedByCenter(unclassified, area);
		int end = offset + Math.min(limit, total - offset);
		return new UnclassifiedPage(List.copyOf(sorted.subList(offset, end)), total);
	}

	/** regionCode는 요청한 단계에서 경계 버전과 상위 코드 확인을 마친 매핑이다. */
	public static Result aggregate(List<Place> candidates, Set<PlaceCategory> categories,
			Function<Place, String> regionCode) {
		Map<String, Region> regions = new TreeMap<>();
		Map<PlaceCategory, Integer> unclassified = new EnumMap<>(PlaceCategory.class);
		for (Place place : PlaceSelection.eligibleInArea(candidates, categories)) {
			String code = regionCode.apply(place);
			if (code == null) {
				unclassified.merge(place.category(), 1, Integer::sum);
			}
			else {
				regions.computeIfAbsent(code, ignored -> new Region(place)).include(place);
			}
		}
		List<Group> groups = regions.entrySet().stream().map(entry -> entry.getValue().group(entry.getKey())).toList();
		return new Result(groups, Map.copyOf(unclassified));
	}

	private static final class Region {

		private final Map<PlaceCategory, Integer> counts = new EnumMap<>(PlaceCategory.class);

		private Place representative;

		private double south;

		private double west;

		private double north;

		private double east;

		Region(Place first) {
			representative = first;
			south = north = first.latitude();
			west = east = first.longitude();
		}

		void include(Place place) {
			counts.merge(place.category(), 1, Integer::sum);
			south = Math.min(south, place.latitude());
			west = Math.min(west, place.longitude());
			north = Math.max(north, place.latitude());
			east = Math.max(east, place.longitude());
			if (place.id().compareTo(representative.id()) < 0) {
				representative = place;
			}
		}

		Group group(String code) {
			return new Group(code, representative.latitude(), representative.longitude(),
					MapArea.of(south, west, north, east), Map.copyOf(counts));
		}

	}

}
