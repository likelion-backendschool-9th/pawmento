package com.pawmento.map.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.exception.WalkNotFoundException;
import com.pawmento.map.application.port.in.SetWalkPauseUseCase;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.SaveWalkPort;
import com.pawmento.map.domain.Walk;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class SetWalkPauseService implements SetWalkPauseUseCase {

	private final LoadWalkPort loadWalkPort;
	private final SaveWalkPort saveWalkPort;
	private final Clock clock;

	@Override
	@Transactional
	public Result set(Long memberId, Long walkId, boolean paused, long expectedPauseVersion) {
		Walk walk = loadWalkPort.loadByIdForUpdate(walkId).orElseThrow(WalkNotFoundException::new);
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		long previousVersion = walk.getPauseVersion();
		walk.setPaused(memberId, now, paused, expectedPauseVersion);
		if (walk.getPauseVersion() != previousVersion) {
			saveWalkPort.save(walk);
		}
		return new Result(walk.getId(), walk.getPausedAt() != null, walk.getPauseVersion(),
				walk.getPausedAt(), walk.pausedDurationSeconds(), now);
	}
}
