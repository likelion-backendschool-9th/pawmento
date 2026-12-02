package com.pawmento.diary.domain;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.diary.domain.exception.InvalidDiaryTitleException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DiaryTitleTest {
  @Test
  @DisplayName("#32-S33/S35 [경계] 기존 무제목을 복원하되 앞뒤 공백을 정리하고 코드 포인트 100자를 허용한다")
  void normalizesAndCountsCodePoints() {
    assertThat(new DiaryTitle(null).value()).isNull();
    assertThat(new DiaryTitle("  ").value()).isNull();
    assertThat(new DiaryTitle("").value()).isNull();
    assertThat(new DiaryTitle("  산책한 날  ").value()).isEqualTo("산책한 날");
    assertThat(new DiaryTitle("가".repeat(100)).value()).hasSize(100);
    assertThat(new DiaryTitle("🐾".repeat(100)).value().codePointCount(0, 200)).isEqualTo(100);
    assertThatThrownBy(() -> new DiaryTitle("가".repeat(101)))
        .isInstanceOf(InvalidDiaryTitleException.class);
    assertThatThrownBy(() -> new DiaryTitle("🐾".repeat(101)))
        .isInstanceOf(InvalidDiaryTitleException.class);
  }
}
