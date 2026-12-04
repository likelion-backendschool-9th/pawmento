package com.pawmento.diary.application.port.in;

/** 삭제하지 않고 운영/호출자가 재확인할 대상. 좌표나 타인의 본문은 포함하지 않는다. */
public record DiaryLocationErasureConflict(Long diaryId, Reason reason) {
  public enum Reason { SCOPE_CONFLICT }
}
