package com.pawmento.diary.application.port.in;

import java.util.List;

/** 조회 뒤 삭제된 행 때문에 targets가 짧아져도 다음 커서를 잃지 않는다. */
public record DiaryLocationErasurePage(List<DiaryLocationErasureTarget> targets, long nextCursor, boolean hasMore) {
  public DiaryLocationErasurePage { targets = List.copyOf(targets); }
}
