package com.pawmento.media.domain;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.media.domain.exception.*;
import java.time.Instant;
import org.junit.jupiter.api.*;

class MediaLocationConsentTest {
  private static final Instant NOW = Instant.parse("2026-11-29T00:00:00Z");

  @Test
  @DisplayName("#33-S13 사진별 동의는 허용된 정책·서버 시각을 기록하고 미동의에 승계되지 않는다")
  void grantRequiresSupportedVersion() {
    for (String version : new String[] {null, "", "unconfirmed", "diary-photo-location-v1"})
      assertThatThrownBy(() -> MediaLocationConsent.grant(version, NOW))
          .isInstanceOf(InvalidMediaException.class);
    var granted = MediaLocationConsent.grant(MediaLocationConsent.POLICY_VERSION, NOW);
    assertThat(granted)
        .isEqualTo(new MediaLocationConsent(true, "diary-photo-location-v2", NOW, null, 1));
    assertThat(MediaLocationConsent.none())
        .isEqualTo(new MediaLocationConsent(false, null, null, null, 0));
  }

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

  @Test
  @DisplayName("#33-S13 저장된 동의의 누락된 정책·시각과 잘못된 revision은 정상 동의로 복원하지 않는다")
  void rejectsCorruptSnapshots() {
    assertThatThrownBy(() -> new MediaLocationConsent(true, null, NOW, null, 1))
        .isInstanceOf(InvalidMediaStateException.class);
    assertThatThrownBy(() -> new MediaLocationConsent(true, "v1", null, null, 1))
        .isInstanceOf(InvalidMediaStateException.class);
    assertThatThrownBy(() -> new MediaLocationConsent(false, "v1", NOW, null, 2))
        .isInstanceOf(InvalidMediaStateException.class);
    assertThatThrownBy(() -> new MediaLocationConsent(true, "v1", NOW, null, 0))
        .isInstanceOf(InvalidMediaStateException.class);
    assertThatThrownBy(() -> new MediaLocationConsent(false, null, null, null, -1))
        .isInstanceOf(InvalidMediaStateException.class);
  }
}
