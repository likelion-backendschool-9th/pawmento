package com.pawmento.map.application.port.in;

import java.time.Instant;

public interface SetWalkPauseUseCase {

	Result set(Long memberId, Long walkId, boolean paused, long expectedPauseVersion);

	record Result(Long walkId, boolean paused, long pauseVersion, Instant pausedAt,
			long pausedDurationSeconds, Instant serverTime) {}
}
