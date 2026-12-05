package com.pawmento.diary.application.port.out;

import com.pawmento.diary.domain.DiaryEntry;
import java.time.LocalDate;
import java.util.List;

public interface LoadAttachedDiaryEntriesPort {
  /**
   * 첨부가 하나 이상 있는 다이어리를 recordedDate DESC, id DESC 순서로 limit개 읽는다. beforeDate·beforeId가 있으면
   * 그 다이어리보다 뒤 순서만 읽고, 없으면 처음부터 읽는다.
   */
  List<DiaryEntry> attached(Long petId, LocalDate beforeDate, Long beforeId, int limit);
}
