package com.pawmento.map.adapter.in.web;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.pawmento.global.security.LoginMember;
import com.pawmento.map.adapter.in.web.exception.InvalidMapRequestException;
import com.pawmento.map.application.service.PlaceRegionQueryService;
import com.pawmento.map.application.service.PlaceRegionQueryService.NamedRegions;
import com.pawmento.map.application.service.PlaceRegionQueryService.Versioned;
import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.PlaceRegionAggregation;
import com.pawmento.map.domain.PlaceRegionMapping.Level;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/maps/places/regions")
class PlaceRegionController {

	private final PlaceRegionQueryService service;

	PlaceRegionController(PlaceRegionQueryService service) {
		this.service = service;
	}

	@GetMapping
	Versioned<NamedRegions> aggregate(@LoginMember Long memberId, HttpServletRequest http) {
		MapQueryParameters query = MapQueryParameters.parse(http.getQueryString(), "minLatitude", "minLongitude",
				"maxLatitude", "maxLongitude", "categories", "level");
		return service.aggregate(area(query), categories(query), level(query))
			.orElseThrow(PlaceRegionController::unavailable);
	}

	@GetMapping("/unclassified")
	Versioned<PlaceRegionAggregation.UnclassifiedPage> unclassified(@LoginMember Long memberId,
			HttpServletRequest http) {
		MapQueryParameters query = MapQueryParameters.parse(http.getQueryString(), "minLatitude", "minLongitude",
				"maxLatitude", "maxLongitude", "categories", "level", "page", "limit");
		long page = query.positiveLong("page");
		long limit = query.positiveLong("limit");
		if (limit > 100) {
			throw InvalidMapRequestException.invalidNumber("limit");
		}
		if (page - 1 > Integer.MAX_VALUE / limit) {
			throw InvalidMapRequestException.invalidNumber("page");
		}
		return service.unclassified(area(query), categories(query), level(query), (int) ((page - 1) * limit),
				(int) limit).orElseThrow(PlaceRegionController::unavailable);
	}

	private static MapArea area(MapQueryParameters query) {
		return MapArea.of(query.latitude("minLatitude"), query.longitude("minLongitude"),
				query.latitude("maxLatitude"), query.longitude("maxLongitude"));
	}

	private static Set<PlaceCategory> categories(MapQueryParameters query) {
		Set<PlaceCategory> categories = EnumSet.noneOf(PlaceCategory.class);
		query.placeCategories("categories").forEach(name -> categories.add(PlaceCategory.valueOf(name)));
		return categories;
	}

	private static Level level(MapQueryParameters query) {
		String level = query.text("level");
		try {
			return Level.valueOf(level);
		}
		catch (IllegalArgumentException exception) {
			throw InvalidMapRequestException.invalidRegionLevel();
		}
	}

	private static ResponseStatusException unavailable() {
		return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "지역 집계 데이터가 준비되지 않았습니다.");
	}

}
