package com.pawmento.diary.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.global.web.StrictJson;
import com.pawmento.global.web.StrictJsonOrNull;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Map;
import tools.jackson.databind.annotation.JsonDeserialize;

// 일기 위치. 서버가 정하는 값(revision·source·sourceAssetId·createdBy 등)과 모르는 키는 400이다.
// NONE·AUTO는 mode만 받는다. 위도·경도 범위와 장소명 길이·공백은 DiaryLocationChange.manual이 확인한다 (#44-S2·S4·S7)
record DiaryLocationRequest(
    @NotNull(message = DiaryRequestValues.MESSAGE)
        @Pattern(regexp = "NONE|AUTO|MANUAL", message = DiaryRequestValues.MESSAGE)
        @JsonDeserialize(using = StrictJson.class)
        String mode,
    @JsonDeserialize(using = StrictJson.class) Double latitude,
    @JsonDeserialize(using = StrictJson.class) Double longitude,
    // null·공백은 이름 없음이다
    @JsonDeserialize(using = StrictJsonOrNull.class) String placeName,
    // 받지 않는 키. 하나라도 있으면 400이다
    @JsonAnySetter Map<String, Object> unknownKeys) {

  @AssertTrue(message = DiaryRequestValues.MESSAGE)
  boolean isManualValuesOnlyForManual() {
    return "MANUAL".equals(mode) || (latitude == null && longitude == null && placeName == null);
  }

  @AssertTrue(message = DiaryRequestValues.MESSAGE)
  boolean isManualCoordinatesPresent() {
    return !"MANUAL".equals(mode) || (latitude != null && longitude != null);
  }

  DiaryLocationChange change() {
    return switch (mode) {
      case "NONE" -> DiaryLocationChange.none();
      case "AUTO" -> DiaryLocationChange.auto();
      default -> DiaryLocationChange.manual(latitude, longitude, placeName);
    };
  }

  @AssertTrue(message = DiaryRequestValues.MESSAGE)
  boolean isKnownKeysOnly() {
    return unknownKeys == null || unknownKeys.isEmpty();
  }
}
