package com.pawmento.diary.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pawmento.diary.domain.exception.InvalidDiaryLocationIntentException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DiaryLocationIntentTest {
  @Test
  @DisplayName("#44-S2 [경계] 수동 좌표는 허용 경계와 0도·남위·서경을 보존하고 범위 밖·비유한값·null은 거부한다")
  void preservesCoordinates() {
    for (double latitude :
        new double[] {-90, Math.nextUp(-90.0), -37.1234567890123, 0, 37.5, Math.nextDown(90.0), 90}) {
      for (double longitude :
          new double[] {
            -180, Math.nextUp(-180.0), -73.1234567890123, 0, 127.5, Math.nextDown(180.0), 180
          }) {
        var value = DiaryLocationIntent.manual(latitude, longitude, "공원");
        assertThat(value.mode())
            .as("좌표=(%s, %s)", latitude, longitude)
            .isEqualTo(DiaryLocationIntent.Mode.MANUAL);
        assertThat(Double.doubleToLongBits(value.latitude()))
            .as("좌표=(%s, %s)", latitude, longitude)
            .isEqualTo(Double.doubleToLongBits(latitude));
        assertThat(Double.doubleToLongBits(value.longitude()))
            .as("좌표=(%s, %s)", latitude, longitude)
            .isEqualTo(Double.doubleToLongBits(longitude));
      }
    }
    for (Double latitude :
        new Double[] {
          null,
          Double.NaN,
          Double.POSITIVE_INFINITY,
          Double.NEGATIVE_INFINITY,
          Math.nextUp(90.0),
          Math.nextDown(-90.0)
        }) {
      assertThatThrownBy(() -> DiaryLocationIntent.manual(latitude, 127.0, null))
          .as("위도=%s", latitude)
          .isInstanceOf(InvalidDiaryLocationIntentException.class);
    }
    for (Double longitude :
        new Double[] {
          null,
          Double.NaN,
          Double.POSITIVE_INFINITY,
          Double.NEGATIVE_INFINITY,
          Math.nextUp(180.0),
          Math.nextDown(-180.0)
        }) {
      assertThatThrownBy(() -> DiaryLocationIntent.manual(37.0, longitude, null))
          .as("경도=%s", longitude)
          .isInstanceOf(InvalidDiaryLocationIntentException.class);
    }
  }

  @Test
  @DisplayName("#44-S7 [경계] 사용자 장소명은 strip 후 255 UTF-16 단위를 검사하며 임의로 자르지 않는다")
  void normalizesUserPlaceName() {
    for (String name : new String[] {null, "", " \t\n ", "\u2003"}) {
      assertThat(DiaryLocationIntent.manual(37.0, 127.0, name).placeName()).isNull();
    }
    assertThat(DiaryLocationIntent.manual(37.0, 127.0, " 공원 ").placeName()).isEqualTo("공원");
    String max = "가".repeat(255);
    assertThat(DiaryLocationIntent.manual(37.0, 127.0, " " + max + " ").placeName()).isEqualTo(max);
    for (String tooLong : new String[] {"가".repeat(256), "🐾".repeat(128)}) {
      assertThatThrownBy(() -> DiaryLocationIntent.manual(37.0, 127.0, tooLong))
          .isInstanceOf(InvalidDiaryLocationIntentException.class);
    }
  }
}
