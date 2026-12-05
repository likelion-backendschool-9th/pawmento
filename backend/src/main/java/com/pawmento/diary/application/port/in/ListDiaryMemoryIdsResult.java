package com.pawmento.diary.application.port.in;

import java.util.List;

// 정원 나비가 고를 수 있는 그 아이의 모든 다이어리 ID다. id 오름차순이다 (#692-R4)
public record ListDiaryMemoryIdsResult(List<Long> diaryIds) {
  public ListDiaryMemoryIdsResult {
    diaryIds = List.copyOf(diaryIds);
  }
}
