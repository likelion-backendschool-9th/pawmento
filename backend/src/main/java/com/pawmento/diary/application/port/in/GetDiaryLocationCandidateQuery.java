package com.pawmento.diary.application.port.in;

import java.util.List;

public record GetDiaryLocationCandidateQuery(
    Long memberId, Long petId, List<Long> attachmentIds, Long diaryId, Long version) {
  public GetDiaryLocationCandidateQuery {
    new DiaryWriteFeatures(attachmentIds, false);
    if (attachmentIds == null
        || (diaryId == null && version != null)
        || (diaryId != null && (diaryId <= 0 || version == null || version < 0)))
      throw new com.pawmento.diary.domain.exception.InvalidDiaryQueryException();
    attachmentIds = List.copyOf(attachmentIds);
  }
}
