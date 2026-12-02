package com.pawmento.media.domain;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.media.domain.exception.MediaStateConflictException;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MediaAssetTest {
  private static final Instant NOW = Instant.parse("2026-11-17T00:00:00Z");

  private MediaAsset asset(long size) {
    return MediaAsset.create(
        1L,
        2L,
        "DIARY_ATTACHMENT",
        "보리.png",
        "image/png",
        size,
        "12345678-1234-1234-1234-123456789abc",
        NOW);
  }

  private MediaAsset ready() {
    var a = asset(3);
    a.begin(NOW);
    a.received(new StoredUpload(3, "a".repeat(64)), NOW);
    a.validated(
        new VerifiedMedia(
            "12345678-1234-1234-1234-123456789abc",
            "image/png",
            3,
            "a".repeat(64),
            null,
            1,
            1,
            null),
        NOW);
    return a;
  }

  @Test
  @DisplayName("#32-S10 새 참조는 READY·미연결 만료를 검사하고 연결된 파일의 재사용은 허용한다")
  void referencesAndExpiry() {
    var pending = asset(3);
    assertThatThrownBy(() -> pending.acquireReference(NOW))
        .isInstanceOf(MediaStateConflictException.class);
    var expired = ready();
    assertThatThrownBy(() -> expired.acquireReference(expired.getUnattachedExpiresAt()))
        .isInstanceOf(MediaStateConflictException.class);
    var linked = ready();
    linked.acquireReference(NOW);
    linked.acquireReference(linked.getUnattachedExpiresAt().plusSeconds(1));
    assertThat(linked.getReferenceCount()).isEqualTo(2);
    linked.releaseReference(NOW);
    linked.requireAttached(2L);
    assertThat(linked.getReferenceCount()).isEqualTo(1);
    linked.releaseReference(NOW);
    assertThatThrownBy(() -> linked.releaseReference(NOW))
        .isInstanceOf(MediaStateConflictException.class);
    assertThatThrownBy(() -> linked.requireAttached(2L))
        .isInstanceOf(MediaStateConflictException.class);
  }
}
