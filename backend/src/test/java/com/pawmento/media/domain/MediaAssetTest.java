package com.pawmento.media.domain;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.media.domain.exception.*;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MediaAssetTest {
  private static final Instant NOW = Instant.parse("2026-11-17T00:00:00Z");
  private static final String KEY = "12345678-1234-1234-1234-123456789abc";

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

  private static MediaAsset create(Long petId, String purpose, String mime) {
    return MediaAsset.create(1L, petId, purpose, "글사진.png", mime, 3, KEY, NOW);
  }

  @Test
  @DisplayName("#361-S8 커뮤니티 이미지는 반려동물 없이 만들고, 반려동물 없이 묻는 업로더만 쓸 수 있다")
  void communityImageHasNoPet() {
    var community = create(null, "COMMUNITY_POST_ATTACHMENT", "image/png");

    assertThat(community.getPetId()).isNull();
    community.requireOwner(1L, null);
    assertThatThrownBy(() -> community.requireOwner(9L, null))
        .isInstanceOf(MediaAccessDeniedException.class);
    assertThatThrownBy(() -> community.requireOwner(1L, 2L))
        .isInstanceOf(MediaAccessDeniedException.class);
  }

  @Test
  @DisplayName("#361-S9 커뮤니티 용도에 반려동물을 붙이거나 음성을 올리면, 반려동물 용도에서 반려동물을 빼면 거절한다")
  void petRuleFollowsPurpose() {
    assertThatThrownBy(() -> create(2L, "COMMUNITY_POST_ATTACHMENT", "image/png"))
        .isInstanceOf(InvalidMediaException.class)
        .hasMessage("커뮤니티 이미지에는 반려동물을 지정할 수 없어요.");
    assertThatThrownBy(() -> create(null, "COMMUNITY_POST_ATTACHMENT", "audio/mpeg"))
        .isInstanceOf(UnsupportedMediaFormatException.class);
    for (String purpose :
        new String[] {"DIARY_ATTACHMENT", "QUESTION_ANSWER_ATTACHMENT", "PET_PROFILE"})
      assertThatThrownBy(() -> create(null, purpose, "image/png"))
          .as(purpose)
          .isInstanceOf(InvalidMediaException.class)
          .hasMessage("회원과 반려동물 정보가 필요합니다.");
    // 반려동물 자산을 petId 없이 요청하면 다른 반려동물로 보고 거절한다
    var diary = asset(3);
    assertThatThrownBy(() -> diary.requireOwner(1L, null))
        .isInstanceOf(MediaAccessDeniedException.class);
  }
}
