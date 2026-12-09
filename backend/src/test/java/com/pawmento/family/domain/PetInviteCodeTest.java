package com.pawmento.family.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PetInviteCodeTest {

	private static final Instant NOW = Instant.parse("2026-11-24T03:00:00Z");
	private static final String HASH = "a".repeat(64);

	@Test
	@DisplayName("#133-S4 [경계] 만료 직전까지만 쓸 수 있고, 만료 시각 정각부터는 쓸 수 없다 (DB의 expires_at > now와 같은 기준)")
	void usableOnlyBeforeExpiry() {
		PetInviteCode code = PetInviteCode.issue(10L, HASH, 1L, NOW);
		Instant expiresAt = code.getExpiresAt();
		// 10분 동안 쓸 수 있다 (12/9 QA, #1046)
		assertThat(expiresAt).isEqualTo(NOW.plus(Duration.ofMinutes(10)));

		assertThat(code.isUsableAt(NOW)).isTrue();
		assertThat(code.isUsableAt(expiresAt.minusNanos(1))).isTrue();
		assertThat(code.isUsableAt(expiresAt)).isFalse();
		assertThat(code.isUsableAt(expiresAt.plusSeconds(1))).isFalse();

		// 배포 전에 24시간으로 저장된 코드도 발급 10분 뒤부터는 쓸 수 없다 (#1059 리뷰)
		PetInviteCode legacy = PetInviteCode.restore(7L, 10L, HASH, 1L, NOW.plus(Duration.ofHours(24)), NOW);
		assertThat(legacy.isUsableAt(NOW.plus(Duration.ofMinutes(10)).minusNanos(1))).isTrue();
		assertThat(legacy.isUsableAt(NOW.plus(Duration.ofMinutes(10)))).isFalse();
		assertThat(legacy.isUsableAt(NOW.plus(Duration.ofHours(1)))).isFalse();
	}
}
