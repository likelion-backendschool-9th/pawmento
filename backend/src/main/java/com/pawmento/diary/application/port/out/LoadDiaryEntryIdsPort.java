package com.pawmento.diary.application.port.out;

import java.util.List;

public interface LoadDiaryEntryIdsPort {
  /** 그 아이의 모든 다이어리 ID를 id 오름차순으로 읽는다. */
  List<Long> entryIds(Long petId);
}
