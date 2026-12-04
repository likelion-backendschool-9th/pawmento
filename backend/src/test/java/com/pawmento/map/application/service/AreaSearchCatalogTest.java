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
	void combinesTransferLinesWithInconsistentSourceNames() {
		assertTransferLines("홍대입구역", "2호선", "경의중앙선", "인천국제공항선");
		assertTransferLines("강남구청역", "7호선", "분당선");
	}

	private void assertTransferLines(String name, String... lines) {
		assertThat(catalog.search(name, Optional.empty()))
			.filteredOn(area -> area.name().equals(name))
			.singleElement()
			.extracting(Area::description)
			.asString().contains(lines);
	}

	@Test
	void combinesSeoulStationLinesWithDistantEntrances() {
		assertTransferLines("서울역", "1호선", "4호선", "인천국제공항선", "경의중앙선");
		assertThat(catalog.search("서울역", Optional.empty()))
			.filteredOn(area -> area.type().equals("STATION"))
			.extracting(Area::name)
			.containsExactly("서울역");
	}

	@Test
	void findsBothDistinctSinchonStationsByCommonName() {
		assertThat(catalog.search("신촌역", Optional.empty()))
			.filteredOn(area -> area.name().equals("신촌역"))
			.extracting(Area::description)
			.containsExactlyInAnyOrder("서울특별시 마포구 · 2호선", "서울특별시 서대문구 · 경의중앙선");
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
