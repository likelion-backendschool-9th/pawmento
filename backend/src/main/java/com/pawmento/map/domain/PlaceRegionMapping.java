package com.pawmento.map.domain;

import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** 같은 경계 버전에서 찾은 코드 후보를 장소의 단계별 지역 코드로 확정한다. */
public record PlaceRegionMapping(String provinceCode, String districtCode, String neighborhoodCode) {

	public enum Level {
		PROVINCE, DISTRICT, NEIGHBORHOOD
	}

	public static PlaceRegionMapping resolve(Set<String> districts, Set<String> neighborhoods,
			Function<String, String> provinceOfDistrict, Function<String, String> districtOfNeighborhood) {
		if (districts.size() != 1) {
			return new PlaceRegionMapping(null, null, null);
		}
		String district = districts.iterator().next();
		String neighborhood = neighborhoods.size() == 1 ? neighborhoods.iterator().next() : null;
		if (neighborhood != null && !Objects.equals(district, districtOfNeighborhood.apply(neighborhood))) {
			neighborhood = null;
		}
		return new PlaceRegionMapping(provinceOfDistrict.apply(district), district, neighborhood);
	}

	public String codeFor(Level level) {
		return switch (level) {
			case PROVINCE -> provinceCode;
			case DISTRICT -> districtCode;
			case NEIGHBORHOOD -> neighborhoodCode;
		};
	}

}
