package com.pawmento.map.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

public interface WalkActivityUseCase {
	// 산책 중 남기는 기록은 사진만 쓴다. 배변·소변은 없앴다 (#979-R6)
	enum Kind { PHOTO }

	record Activity(UUID id, Kind kind, double latitude, double longitude, Instant recordedAt, boolean hasPhoto) {}

	List<Activity> list(Long memberId, Long walkId);

	void add(Long memberId, Long walkId, Activity activity, Supplier<byte[]> photoSource);

	byte[] photo(Long memberId, Long walkId, UUID activityId);
}
