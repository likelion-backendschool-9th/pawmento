package com.pawmento.map.application.service;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.out.LoadPlaceRegionsPort;
import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.PlaceRegionAggregation;
import com.pawmento.map.domain.PlaceRegionMapping;

@Service
public class PlaceRegionQueryService {

	private final LoadPlaceRegionsPort regions;

	public PlaceRegionQueryService(LoadPlaceRegionsPort regions) {
		this.regions = regions;
	}

	public record Versioned<T>(String boundaryVersion, T result) {
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
	public Optional<Versioned<PlaceRegionAggregation.Result>> aggregate(MapArea area, Set<PlaceCategory> categories,
			PlaceRegionMapping.Level level) {
		Objects.requireNonNull(level);
		return load(area, categories).map(snapshot ->
				new Versioned<>(snapshot.boundaryVersion(), snapshot.aggregate(categories, level)));
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
	public Optional<Versioned<PlaceRegionAggregation.UnclassifiedPage>> unclassified(MapArea area,
			Set<PlaceCategory> categories, PlaceRegionMapping.Level level, int offset, int limit) {
		Objects.requireNonNull(level);
		if (offset < 0 || limit < 1 || limit > 100) {
			throw new IllegalArgumentException("페이지 범위가 올바르지 않습니다.");
		}
		return load(area, categories).map(snapshot ->
				new Versioned<>(snapshot.boundaryVersion(), snapshot.unclassified(area, categories, level, offset, limit)));
	}

	private Optional<PlaceRegionReadModel.AreaSnapshot> load(MapArea area, Set<PlaceCategory> categories) {
		if (categories.isEmpty()) {
			throw new IllegalArgumentException("종류가 하나 이상 필요합니다.");
		}
		return regions.loadActive(area, categories).map(snapshot -> new PlaceRegionReadModel.AreaSnapshot(
				snapshot.boundaryVersion(), snapshot.candidates(), snapshot.assignments().entrySet().stream()
					.collect(Collectors.toMap(entry -> entry.getKey(), entry -> {
						var assignment = entry.getValue();
						return new PlaceRegionReadModel.Assignment(snapshot.boundaryVersion(), assignment.latitude(),
								assignment.longitude(), assignment.mapping());
					}))));
	}

}
