package com.pawmento.map.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.pawmento.map.application.exception.WalkNotFoundException;
import com.pawmento.map.application.port.in.WalkActivityUseCase;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.RecordLocationUsagePort;
import com.pawmento.map.application.port.out.RequireLocationConsentPort;
import com.pawmento.map.application.port.out.WalkActivityStore;
import com.pawmento.map.domain.Walk;
import com.pawmento.map.domain.WalkPoint;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class WalkActivityService implements WalkActivityUseCase {
	private static final int MAX_ACTIVITIES = 100;

	private final LoadWalkPort walks;
	private final WalkActivityStore activities;
	private final RequireLocationConsentPort consent;
	private final RecordLocationUsagePort usage;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public List<Activity> list(Long memberId, Long walkId) {
		requireOwner(memberId, walkId);
		return activities.listActivities(walkId);
	}

	@Override
	@Transactional
	public void add(Long memberId, Long walkId, Activity activity, Supplier<byte[]> photoSource) {
		requireOwner(memberId, walkId);
		consent.requireConsent(memberId);
		byte[] photo = photoSource.get();
		Walk walk = walks.loadByIdForUpdate(walkId).orElseThrow(WalkNotFoundException::new);
        if (photo != null && activity.kind() != Kind.PHOTO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사진 활동에만 사진을 저장할 수 있어요.");
        }
        var existing = activities.listActivities(walkId);
		if (existing.stream().anyMatch(item -> item.id().equals(activity.id()))) return;
		var now = clock.instant();
		walk.requireAcceptingPoints(memberId, now, 1);
		if (existing.size() >= MAX_ACTIVITIES) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "한 산책의 활동은 100개까지 기록할 수 있어요.");
		}
		var recordedAt = activity.recordedAt().truncatedTo(ChronoUnit.MICROS);
		if (recordedAt.isBefore(walk.getStartedAt().minusSeconds(5)) || recordedAt.isAfter(now.plusSeconds(5))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "활동 기록 시각을 확인해 주세요.");
		}
		WalkPoint.of(walkId, activity.latitude(), activity.longitude(), recordedAt);
		activities.insertActivity(walkId, new Activity(activity.id(), activity.kind(),
				activity.latitude(), activity.longitude(), recordedAt, photo != null), photo);
		usage.recordWalk(memberId);
	}

	@Override
	@Transactional(readOnly = true)
	public byte[] photo(Long memberId, Long walkId, UUID activityId) {
		requireOwner(memberId, walkId);
		return activities.loadPhoto(walkId, activityId);
	}

	private void requireOwner(Long memberId, Long walkId) {
		var ownership = walks.loadOwnership(walkId).orElseThrow(WalkNotFoundException::new);
		Walk.requireOwner(ownership.createdBy(), memberId);
	}
}
