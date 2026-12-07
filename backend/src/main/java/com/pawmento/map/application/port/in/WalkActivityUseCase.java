package com.pawmento.map.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface WalkActivityUseCase {
	enum Kind { STOOL, URINE, PHOTO }

	record Activity(UUID id, Kind kind, double latitude, double longitude, Instant recordedAt) {}

	List<Activity> list(Long memberId, Long walkId);

	void add(Long memberId, Long walkId, Activity activity);
}
