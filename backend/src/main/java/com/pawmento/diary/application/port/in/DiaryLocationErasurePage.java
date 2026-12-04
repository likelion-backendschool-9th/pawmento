package com.pawmento.diary.application.port.in;

import java.util.List;

/** hasMore는 조회의 끝만 나타낸다. unresolved가 있으면 파기 작업 전체를 완료 처리할 수 없다. */
public record DiaryLocationErasurePage(
    List<DiaryLocationErasureTarget> targets, List<DiaryLocationErasureConflict> unresolved,
    long nextCursor, boolean hasMore) {
  public DiaryLocationErasurePage {
    targets = List.copyOf(targets);
    unresolved = List.copyOf(unresolved);
  }
}
