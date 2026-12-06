package com.pawmento.diary.application.service;

import com.pawmento.diary.application.exception.DiaryFeatureUnavailableException;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;

final class DiaryWritePolicy {
  private DiaryWritePolicy() {}

  static void requireSupported(DiaryWriteFeatures features) {
    if (features.location().kind()
            == com.pawmento.diary.application.port.in.DiaryLocationChange.Kind.AUTO
        && (features.location().intent() == null || features.expectedLocations() == null))
      throw new DiaryFeatureUnavailableException();
  }

  // 이 저장이 위치를 새로 쓰는지. AUTO·MANUAL을 보내거나, 저장된 AUTO 일기의 첨부를 보내 서버가 대표 위치를 다시 고르면 true다.
  // NONE이나 위치를 생략하고 첨부도 보내지 않은 저장은 false라 동의 없이 된다 (#678-S3)
  static boolean writesLocation(
      DiaryWriteFeatures features, com.pawmento.diary.domain.DiaryLocationIntent saved) {
    var kind = features.location().kind();
    if (kind == com.pawmento.diary.application.port.in.DiaryLocationChange.Kind.AUTO
        || kind == com.pawmento.diary.application.port.in.DiaryLocationChange.Kind.MANUAL)
      return true;
    return kind == com.pawmento.diary.application.port.in.DiaryLocationChange.Kind.KEEP
        && saved != null
        && saved.mode() == com.pawmento.diary.domain.DiaryLocationIntent.Mode.AUTO
        && features.attachmentIds() != null;
  }
}
