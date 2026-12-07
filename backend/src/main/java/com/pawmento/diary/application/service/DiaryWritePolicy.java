package com.pawmento.diary.application.service;

import com.pawmento.diary.application.exception.DiaryFeatureUnavailableException;
import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.diary.domain.DiaryLocationIntent;

final class DiaryWritePolicy {
  private DiaryWritePolicy() {}

  static void requireSupported(DiaryWriteFeatures features) {
    if (features.location().kind() == DiaryLocationChange.Kind.AUTO
        && (features.location().intent() == null || features.expectedLocations() == null))
      throw new DiaryFeatureUnavailableException();
  }

  // 이 저장이 위치를 새로 쓰는지. AUTO·MANUAL을 보내거나, 저장된 AUTO 일기의 첨부를 보내 서버가 대표 위치를 다시 고르면 true다.
  // NONE이나 위치를 생략하고 첨부도 보내지 않은 저장은 false라 동의 없이 된다 (#678-S3)
  static boolean writesLocation(DiaryWriteFeatures features, DiaryLocationIntent saved) {
    var kind = features.location().kind();
    if (kind == DiaryLocationChange.Kind.AUTO || kind == DiaryLocationChange.Kind.MANUAL)
      return true;
    return keepsSavedAuto(kind, saved) && features.attachmentIds() != null;
  }

  // 위치를 쓰는 저장은 회원 위치 게이트 안에서 읽은 동의 세대를 함께 받아야 한다. 없으면 서비스가 게이트를 빠뜨린 것이다 (#776)
  static long requireRevision(Long revision) {
    if (revision == null)
      throw new IllegalStateException("위치를 쓰는 저장은 회원 위치 게이트 안에서 읽은 동의 세대가 필요합니다.");
    return revision;
  }

  // 위치를 그대로 두는(KEEP) 저장인데 저장된 위치가 AUTO라, 서버가 첨부에서 대표 위치를 다시 고르는 경우.
  // 공개 확인(needsDisclosure), 대표 위치 다시 고르기(resolve), 동의 확인(writesLocation)이 같은 판단을 쓴다
  static boolean keepsSavedAuto(DiaryLocationChange.Kind kind, DiaryLocationIntent saved) {
    return kind == DiaryLocationChange.Kind.KEEP
        && saved != null
        && saved.mode() == DiaryLocationIntent.Mode.AUTO;
  }
}
