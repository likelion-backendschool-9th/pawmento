package com.pawmento.diary.application.port.in;

import java.time.LocalDate;
import java.util.List;

// 일상 홈의 다이어리 카드가 쓰는 요약이다. 썸네일은 첨부 ID만 담고 경로는 웹 어댑터가 만든다 (#692-R1)
// "지난 오늘"은 #721에서 기능을 없애 두지 않는다
public record GetDiarySummaryResult(Long petId, long count, List<Photo> photos) {
  public GetDiarySummaryResult {
    photos = List.copyOf(photos);
  }

  public record Photo(Long diaryId, String title, LocalDate recordedDate, Long thumbnailAssetId) {}
}
