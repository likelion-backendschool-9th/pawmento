package com.pawmento.diary.application.port.in;

import java.time.LocalDate;
import java.util.List;

// 정원 나비 모달의 미리보기 재료다. 위치는 넣지 않는다. attachments는 사용 가능한 첨부만 첨부 순서대로 담고, 썸네일과 음성
// 유무는 garden이 고른다 (#692-R4)
public record GetDiaryMemoryResult(
    Long diaryId,
    String title,
    String content,
    String authorName,
    LocalDate recordedDate,
    List<Attachment> attachments) {
  public GetDiaryMemoryResult {
    attachments = List.copyOf(attachments);
  }

  public record Attachment(Long assetId, String type, boolean thumbnail) {}
}
