package com.pawmento.media.domain;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.media.domain.exception.InvalidMediaStateException;
import java.time.Instant;
import org.junit.jupiter.api.*;

class MediaLocationConsentTest {
  private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

  @Test
  @DisplayName("#44-S11 철회는 동의 이력을 보존하고 revision을 증가시키며 반복 철회는 변경하지 않는다")
  void revokeIsMonotonicAndIdempotent() {
    var granted = new MediaLocationConsent(true, "diary-photo-location-v1", NOW, null, 1);
    var revoked = granted.revoke(NOW.plusSeconds(1));
    assertThat(revoked)
        .isEqualTo(
            new MediaLocationConsent(false, granted.policyVersion(), NOW, NOW.plusSeconds(1), 2));
    assertThat(revoked.revoke(NOW.plusSeconds(2))).isSameAs(revoked);
    assertThat(MediaLocationConsent.none().revoke(NOW)).isEqualTo(MediaLocationConsent.none());
    assertThatThrownBy(() -> granted.revoke(NOW.minusSeconds(1)))
        .isInstanceOf(InvalidMediaStateException.class);
  }
}
