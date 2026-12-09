package com.pawmento.diary.application.port.in;

import java.time.Instant;

/** 좌표는 일반 첨부 메타데이터와 분리하며 기대 동의 revision은 서버 내부에서만 사용한다. */
public record DiaryPhotoLocation(
    Long assetId,
    boolean consentedImage,
    long revision,
    Double latitude,
    Double longitude,
    String placeName,
    Instant consentGrantedAt) {
  @Override
  public String toString() {
    return "DiaryPhotoLocation[REDACTED]";
  }
}
