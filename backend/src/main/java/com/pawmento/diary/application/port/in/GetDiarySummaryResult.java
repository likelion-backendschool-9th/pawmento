package com.pawmento.diary.application.port.in;

import java.time.LocalDate;
import java.util.List;

// 일상 홈의 다이어리 카드가 쓰는 요약이다. 썸네일은 첨부 ID만 담고 경로는 웹 어댑터가 만든다 (#692-R1)
public record GetDiarySummaryResult(
    Long petId, LocalDate today, long count, List<Photo> photos, List<PastDay> onThisDay) {
  public GetDiarySummaryResult {
    photos = List.copyOf(photos);
    onThisDay = List.copyOf(onThisDay);
  }

  public record Photo(Long diaryId, String title, LocalDate recordedDate, Long thumbnailAssetId) {}

  // 사진이 없으면 thumbnailAssetId가 null이다
  public record PastDay(
      Long diaryId, String title, LocalDate recordedDate, int yearsAgo, Long thumbnailAssetId) {}
}
