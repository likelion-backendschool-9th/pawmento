package com.pawmento.diary.application.port.out;

import com.pawmento.diary.domain.DiaryEntry;
import java.time.LocalDate;
import java.util.List;

public interface LoadPastDiaryEntriesPort {
  /** today와 월·일이 같고 연도가 이전인 다이어리를 recordedDate DESC, id DESC 순서로 limit개 읽는다. */
  List<DiaryEntry> onThisDay(Long petId, LocalDate today, int limit);
}
