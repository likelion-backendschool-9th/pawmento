package com.pawmento.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/** 기본으로 실제 시각을 따르며 테스트에서 필요한 시각에 고정할 수 있다. */
public final class TestClock extends Clock {

	private final Clock systemClock;
	private final AtomicReference<Instant> fixedInstant;

	public TestClock() {
		this(Clock.system(ZoneId.of("Asia/Seoul")), new AtomicReference<>());
	}

	private TestClock(Clock systemClock, AtomicReference<Instant> fixedInstant) {
		this.systemClock = systemClock;
		this.fixedInstant = fixedInstant;
	}

	public void setInstant(Instant instant) {
		fixedInstant.set(Objects.requireNonNull(instant));
	}

	public void reset() {
		fixedInstant.set(null);
	}

	@Override
	public ZoneId getZone() {
		return systemClock.getZone();
	}

	@Override
	public Clock withZone(ZoneId zone) {
		return new TestClock(systemClock.withZone(zone), fixedInstant);
	}

	@Override
	public Instant instant() {
		Instant instant = fixedInstant.get();
		return instant != null ? instant : systemClock.instant();
	}

}
