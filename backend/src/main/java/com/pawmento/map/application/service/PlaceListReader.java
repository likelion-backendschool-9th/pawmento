package com.pawmento.map.application.service;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.in.ListPlacesResult;
import com.pawmento.map.application.port.out.LoadPlaceDataAsOfPort;
import com.pawmento.map.application.port.out.LoadPlacesPort;
import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.Place;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.PlaceSelection;

import lombok.RequiredArgsConstructor;

// 장소 목록 조회의 읽기 부분. "내 위치" 확인자료는 이 트랜잭션 전에 서비스가 남긴다 (#510-S5)
@Component
@RequiredArgsConstructor
class PlaceListReader {

	// 한 번에 돌려주는 장소의 최대 개수. 넘으면 잘렸다고 알려 준다
	private static final int MAX_PLACES = 500;

	private final LoadPlacesPort loadPlacesPort;

	private final LoadPlaceDataAsOfPort loadPlaceDataAsOfPort;

	/**
	 * 장소 목록과 가져온 시각을 같은 읽기 스냅샷(REPEATABLE READ)에서 읽는다. 기본 격리 수준에서는 두 조회 사이에 가져오기가 커밋되면
	 * 이전 장소 목록에 새 가져온 시각이 붙어 데이터가 실제보다 새것처럼 보인다. 이미 열린 트랜잭션 안에서 부르면 격리 수준 지정이
	 * 무시되므로 새 읽기 트랜잭션을 시작한다. 장소를 먼저 읽어 스냅샷이 거기서 시작되게 한다(#172-S21).
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
	ListPlacesResult read(MapArea area, Set<PlaceCategory> categories) {
		List<Place> candidates = loadPlacesPort.loadInArea(area, categories);
		PlaceSelection.Selected selected = PlaceSelection.select(candidates, area, categories, MAX_PLACES);
		return new ListPlacesResult(selected.places().stream().map(PlaceListReader::toItem).toList(),
				selected.truncated(), dataAsOf(selected.places(), categories));
	}

	// 가져온 시각을 정하는 규칙은 장소 검색과 같다(PlaceDataAsOf, #172-S21)
	private Instant dataAsOf(List<Place> places, Set<PlaceCategory> requested) {
		return PlaceDataAsOf.of(loadPlaceDataAsOfPort, places, requested);
	}

	private static ListPlacesResult.Item toItem(Place place) {
		return new ListPlacesResult.Item(place.id(), place.category().name(), place.name(), place.address(),
				place.phone(), place.latitude(), place.longitude(), place.open24h(),
				place.open24hBasis() == null ? null : place.open24hBasis().name(), place.openingHours(),
				place.closedDays());
	}

}
