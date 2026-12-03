package com.pawmento.map.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.pawmento.map.application.port.in.SearchPlacesResult.Area;
import com.pawmento.map.domain.PlaceSearch;

class AreaSearchCatalogTest {

	private final AreaSearchCatalog catalog = new AreaSearchCatalog();

	@Test
	void recognizesStationWithAndWithoutSuffix() {
		var station = catalog.search("화곡역", Optional.empty()).getFirst();
		assertThat(station.type()).isEqualTo("STATION");
		assertThat(station.description()).contains("5호선");
		assertThat(catalog.search("화곡", Optional.of(new PlaceSearch.Center(37.54, 126.84)))).contains(station);
	}

	@Test
	void listsTransferLinesOnOneCandidate() {
		assertThat(catalog.search("강남역", Optional.empty()))
			.filteredOn(area -> area.name().equals("강남역"))
			.singleElement()
			.extracting(Area::description)
			.asString().contains("2호선", "신분당선");
		assertThat(catalog.search("강남", Optional.empty()))
			.extracting(Area::name)
			.contains("강남역", "강남구");
	}

	@Test
	void recognizesShortAndFullRegionNames() {
		for (String query : new String[] {"서울 강남구", "서울특별시 강남구"}) {
			assertThat(catalog.search(PlaceSearch.normalize(query), Optional.empty()).getFirst().name())
				.isEqualTo("강남구");
		}
		assertThat(catalog.search("서울", Optional.empty())).hasSize(5);
		assertThat(catalog.search("없는검색어", Optional.empty())).isEmpty();
	}
}
