package com.pawmento.map.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.pawmento.map.domain.exception.WalkNotInProgressException;
import com.pawmento.map.domain.exception.WalkPausedException;

// 시나리오는 docs/map/walk-route.md에 있다. 산책 객체가 스스로 지키는 규칙만 확인한다
class WalkTest {

	private static final Instant START = Instant.parse("2026-11-17T01:00:00Z");

	private static Walk startedAt(Instant now) {
		return Walk.start(10L, 1L, now);
	}

	private static Walk restored(Instant endedAt, Instant lastActivityAt) {
		return Walk.restore(5L, 10L, 1L, START, endedAt, lastActivityAt);
	}

	@Test
	@DisplayName("#73-S12 [경계] 마지막 활동 후 5분 이내(정확히 5분 포함)면 진행 중, 5분을 넘으면 중단이다")
	void statusByLastActivity() {
		Walk walk = startedAt(START);

		assertThat(walk.status(START.plusSeconds(60))).isEqualTo(WalkStatus.IN_PROGRESS);
		assertThat(walk.status(START.plusSeconds(300))).isEqualTo(WalkStatus.IN_PROGRESS);
		assertThat(walk.status(START.plusSeconds(301))).isEqualTo(WalkStatus.INTERRUPTED);
	}

	@Test
	@DisplayName("#73-S4 좌표를 받았다고 기록하면 마지막 활동 시각이 갱신되어 중단 시각이 뒤로 밀리고(정확히 5분 전에 마지막 활동한 산책도 갱신할 수 있다), 받아도 되는지 검사만 하는 메서드는 마지막 활동 시각을 바꾸지 않는다")
	void markPointsReceivedRefreshesActivity() {
		Walk walk = startedAt(START);
		Instant later = START.plusSeconds(240);

		walk.requireAcceptingPoints(1L, later, 4);
		walk.markPointsReceived(later);

		assertThat(walk.getLastActivityAt()).isEqualTo(later);
		assertThat(walk.status(later.plusSeconds(300))).isEqualTo(WalkStatus.IN_PROGRESS);

		Walk atBoundary = startedAt(START);
		atBoundary.markPointsReceived(START.plusSeconds(300));
		assertThat(atBoundary.getLastActivityAt()).isEqualTo(START.plusSeconds(300));

		// 받아도 되는지 검사만 하는 메서드는 상태를 바꾸지 않는다
		Walk checked = startedAt(START);
		Instant checkedAt = START.plusSeconds(120);

		checked.requireAcceptingPoints(1L, checkedAt, 4);
		checked.requireCapacity(0, 4);

		assertThat(checked.getLastActivityAt()).isEqualTo(START);
		assertThat(checked.getEndedAt()).isNull();
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource({ "INTERRUPTED, , 600", "ENDED, 60, 90" })
	@DisplayName("#73-S3 검사 없이 직접 불러도 끝났거나 중단된 산책은 활동 시각과 상태가 그대로다")
	void markPointsReceivedKeepsClosedWalk(WalkStatus status, Long endedAfter, long nowAfter) {
		Instant endedAt = endedAfter == null ? null : START.plusSeconds(endedAfter);
		Instant lastActivity = endedAt == null ? START : endedAt;
		Walk walk = restored(endedAt, lastActivity);
		Instant now = START.plusSeconds(nowAfter);

		assertThatThrownBy(() -> walk.markPointsReceived(now)).isInstanceOf(WalkNotInProgressException.class);

		assertThat(walk.getLastActivityAt()).isEqualTo(lastActivity);
		assertThat(walk.status(now)).isEqualTo(status);
	}

	@Test
	@DisplayName("#809-S2 정지한 산책은 정확히 24시간부터 중단된다")
	void pausedWalkExpiresAfter24Hours() {
		Walk walk = startedAt(START);
		Instant pausedAt = START.plusSeconds(60);
		walk.setPaused(1L, pausedAt, true, 0);

		assertThatThrownBy(() -> walk.requireAcceptingPoints(1L, pausedAt.plusSeconds(1), 1))
			.isInstanceOf(WalkPausedException.class);
		walk.requireAcceptingPoints(1L, pausedAt.plusSeconds(1), 1, true);
		assertThat(walk.recordedWhilePaused(pausedAt.minusMillis(1))).isFalse();
		assertThat(walk.recordedWhilePaused(pausedAt)).isTrue();
		assertThat(walk.status(pausedAt.plusSeconds(360))).isEqualTo(WalkStatus.IN_PROGRESS);
		assertThat(walk.status(pausedAt.plusSeconds(86_399))).isEqualTo(WalkStatus.IN_PROGRESS);
		assertThat(walk.status(pausedAt.plusSeconds(86_400))).isEqualTo(WalkStatus.INTERRUPTED);
	}

	@Test
	@DisplayName("#809-S4 활동 시간에는 조회 기준과 겹치는 정지 구간만 차감한다")
	void excludesOnlyOverlappingPauseTime() {
		Walk walk = startedAt(START);
		walk.setPaused(1L, START.plusSeconds(60), true, 0);
		walk.setPaused(1L, START.plusSeconds(160), false, 1);

		assertThat(walk.activeSecondsUntil(START.plusSeconds(50))).isEqualTo(50);
		assertThat(walk.activeSecondsUntil(START.plusSeconds(90))).isEqualTo(60);
		assertThat(walk.activeSecondsUntil(START.plusSeconds(180))).isEqualTo(80);
	}

}
