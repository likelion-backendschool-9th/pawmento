package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.GetDiaryLocationCandidateQuery;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.domain.DiaryLocationIntent;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 후보 조회의 읽기 부분. 주소 조회와 확인자료 기록은 이 트랜잭션이 끝난 뒤에 한다 (#678-S2, #510)
@Component
@RequiredArgsConstructor
class DiaryLocationCandidateReader {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntryPort load;
  private final DiaryAttachmentsPort attachments;
  private final DiaryMediaPort media;

  @Transactional(readOnly = true)
  DiaryLocationIntent select(GetDiaryLocationCandidateQuery q) {
    access.requireAccess(q.memberId(), q.petId());
    List<Long> previous = List.of();
    if (q.diaryId() != null) {
      var entry = DiaryEntryAccess.load(load, q.petId(), q.diaryId());
      entry.requireAuthor(q.memberId());
      DiaryEntryAccess.version(entry, q.version());
      previous = attachments.find(entry.getId());
    }
    return DiaryAutomaticLocations.select(
        media.locations(q.memberId(), q.petId(), previous, q.attachmentIds()), null, false);
  }
}
