package com.pawmento.map.application.service;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.pawmento.map.application.port.in.ListPlacesQuery;
import com.pawmento.map.application.port.in.ListPlacesResult;
import com.pawmento.map.application.port.in.ListPlacesUseCase;
import com.pawmento.map.application.port.out.RecordLocationUsagePort;
import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.PlaceCategory;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListPlacesService implements ListPlacesUseCase {

	private final PlaceListReader reader;

	private final RecordLocationUsagePort usage;

	// 잘못된 요청은 기록하기 전에 거절한다. "내 위치"로 만든 영역이면 장소를 읽기 전에 따로 커밋하고, 장소는 Reader의
	// 읽기 스냅샷에서 읽는다. 읽기 트랜잭션 안에서 남기면 커넥션을 하나 더 쥔다 (#510-S5, #677 리뷰)
	@Override
	public ListPlacesResult list(ListPlacesQuery query) {
		if (query.categories().isEmpty()) {
			throw new IllegalArgumentException("종류가 하나 이상 필요합니다.");
		}
		Set<PlaceCategory> categories = toCategories(query.categories());
		MapArea area = MapArea.of(query.minLatitude(), query.minLongitude(), query.maxLatitude(),
				query.maxLongitude());
		if (query.nearMeMemberId() != null) {
			usage.recordNearMe(query.nearMeMemberId());
		}
		return reader.read(area, categories);
	}

	// 웹 어댑터가 이름을 검사한 뒤에 오므로 모르는 이름은 호출한 쪽의 버그다(IllegalArgumentException)
	private static Set<PlaceCategory> toCategories(Set<String> names) {
		Set<PlaceCategory> categories = EnumSet.noneOf(PlaceCategory.class);
		names.forEach(name -> categories.add(PlaceCategory.valueOf(name)));
		return categories;
	}

}
