package com.pawmento.map.application.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.in.SearchPlacesResult.Area;
import com.pawmento.map.domain.PlaceSearch;

@Component
class AreaSearchCatalog {

	private static final class Catalog {
		private static final List<Entry> ENTRIES = load();
	}

	List<Area> search(String key, Optional<PlaceSearch.Center> center) {
		var entries = Catalog.ENTRIES;
		if (entries == null) {
			return null;
		}
		return entries.stream()
			.map(entry -> new Match(entry, entry.rank(key), 0.0))
			.filter(match -> match.rank() != Integer.MAX_VALUE)
			.map(match -> new Match(match.entry(), match.rank(), center.map(match.entry()::distance).orElse(0.0)))
			.sorted(Comparator.comparingInt(Match::rank)
				.thenComparingDouble(Match::distance)
				.thenComparing(match -> match.entry().area().description())
				.thenComparing(match -> match.entry().id()))
			.limit(5)
			.map(match -> match.entry().area())
			.toList();
	}

	private static List<Entry> load() {
		var resource = new ClassPathResource("map/area-search.tsv");
		try (var reader = new BufferedReader(new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8))) {
			var catalog = reader.lines().map(Entry::parse).toList();
			if (catalog.isEmpty()) {
				throw new IllegalArgumentException("Empty map area catalog");
			}
			return catalog;
		}
		catch (IOException | RuntimeException failure) {
			LoggerFactory.getLogger(AreaSearchCatalog.class).error("Map area catalog unavailable", failure);
			return null;
		}
	}

	private record Match(Entry entry, int rank, double distance) {
	}

	private record Entry(String id, Area area, String full, List<String> aliases) {

		static Entry parse(String line) {
			String[] fields = line.split("\t", -1);
			if (fields.length != 7 || !List.of("STATION", "REGION").contains(fields[0])) {
				throw new IllegalArgumentException("Invalid map area catalog record");
			}
			var area = new Area(fields[0], fields[2], fields[3],
					Double.parseDouble(fields[4]), Double.parseDouble(fields[5]));
			String full = key(fields[0].equals("REGION") ? fields[3] : fields[2]);
			List<String> aliases = Stream.concat(Stream.of(fields[2]), Arrays.stream(fields[6].split("\\|")))
				.map(Entry::key)
				.distinct()
				.toList();
			return new Entry(fields[1], area, full, aliases);
		}

		int rank(String query) {
			if (full.equals(query)) {
				return 0;
			}
			if (aliases.contains(query)) {
				return 1;
			}
			if (full.startsWith(query) || aliases.stream().anyMatch(alias -> alias.startsWith(query))) {
				return 2;
			}
			return full.contains(query) || aliases.stream().anyMatch(alias -> alias.contains(query))
				? 3 : Integer.MAX_VALUE;
		}

		double distance(PlaceSearch.Center center) {
			double latitude = Math.toRadians(area.latitude() - center.latitude());
			double longitude = Math.toRadians(area.longitude() - center.longitude());
			return Math.pow(Math.sin(latitude / 2), 2)
				+ Math.cos(Math.toRadians(area.latitude())) * Math.cos(Math.toRadians(center.latitude()))
				* Math.pow(Math.sin(longitude / 2), 2);
		}

		private static String key(String text) {
			return PlaceSearch.matchKey(text);
		}
	}
}
