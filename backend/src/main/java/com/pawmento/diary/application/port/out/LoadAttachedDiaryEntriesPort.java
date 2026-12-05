package com.pawmento.diary.application.port.out;

import com.pawmento.diary.domain.DiaryEntry;
import java.util.List;

public interface LoadAttachedDiaryEntriesPort {
  /** 첨부가 하나 이상 있는 다이어리를 recordedDate DESC, id DESC 순서로 offset부터 limit개 읽는다. */
  List<DiaryEntry> attached(Long petId, long offset, int limit);
}
