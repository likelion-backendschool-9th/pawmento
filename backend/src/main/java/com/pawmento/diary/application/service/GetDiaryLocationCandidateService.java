package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class GetDiaryLocationCandidateService implements GetDiaryLocationCandidateUseCase {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntryPort load;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;

  @Transactional(readOnly = true)
  public DiaryLocationCandidateResult get(GetDiaryLocationCandidateQuery q) {
    access.requireAccess(q.memberId(), q.petId());
    List<Long> previous = List.of();
    if (q.diaryId() != null) {
      var entry = DiaryEntryAccess.load(load, q.petId(), q.diaryId());
      entry.requireAuthor(q.memberId());
      DiaryEntryAccess.version(entry, q.version());
      previous = attachments.find(entry.getId());
    }
    var value =
        DiaryAutomaticLocations.select(
            media.locations(q.memberId(), q.petId(), previous, q.attachmentIds()), null, false);
    return new DiaryLocationCandidateResult(
        value.sourceAssetId(), value.latitude(), value.longitude());
  }
}
