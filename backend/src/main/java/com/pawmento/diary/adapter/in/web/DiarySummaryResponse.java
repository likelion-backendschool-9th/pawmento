package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.application.port.in.GetDiarySummaryResult;
import java.time.LocalDate;
import java.util.List;

public record DiarySummaryResponse(
    Long petId, LocalDate today, long count, List<Photo> photos, List<PastDay> onThisDay) {
  public record Photo(Long diaryId, String title, LocalDate recordedDate, String thumbnailUrl) {}

  public record PastDay(
      Long diaryId, String title, LocalDate recordedDate, int yearsAgo, String thumbnailUrl) {}

  static DiarySummaryResponse from(GetDiarySummaryResult r) {
    return new DiarySummaryResponse(
        r.petId(),
        r.today(),
        r.count(),
        r.photos().stream()
            .map(
                p ->
                    new Photo(
                        p.diaryId(),
                        p.title(),
                        p.recordedDate(),
                        thumbnail(r.petId(), p.diaryId(), p.thumbnailAssetId())))
            .toList(),
        r.onThisDay().stream()
            .map(
                d ->
                    new PastDay(
                        d.diaryId(),
                        d.title(),
                        d.recordedDate(),
                        d.yearsAgo(),
                        thumbnail(r.petId(), d.diaryId(), d.thumbnailAssetId())))
            .toList());
  }

  // 다이어리 상세 첨부의 thumbnailUrl과 같은 인증 경로다(DiaryEntryResponse)
  private static String thumbnail(Long pet, Long diary, Long asset) {
    if (asset == null) return null;
    return "/api/v1/diaries/" + diary + "/attachments/" + asset + "/thumbnail?petId=" + pet;
  }
}
