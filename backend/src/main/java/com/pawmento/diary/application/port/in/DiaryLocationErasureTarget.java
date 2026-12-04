package com.pawmento.diary.application.port.in;

import com.pawmento.diary.domain.exception.InvalidDiaryQueryException;

/** 좌표를 작업 payload에 복사하지 않는다. 원본/핀의 관측 세대만 보관한다. */
public record DiaryLocationErasureTarget(
    Long diaryId, Long diaryVersion, Long pinRowId, Long pinRevision, Long pinMutationVersion) {
  public DiaryLocationErasureTarget {
    if (diaryId == null || diaryId <= 0 || (diaryVersion != null && diaryVersion < 0)
        || (pinRowId == null) != (pinRevision == null)
        || (pinRowId == null) != (pinMutationVersion == null)
        || (pinRowId != null && pinRowId <= 0)
        || (diaryVersion == null && pinRowId == null)) throw new InvalidDiaryQueryException();
  }
}
