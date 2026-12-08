package com.pawmento.diary.application.port.out;

import java.util.List;
import java.util.Set;

public interface LoadDiaryLocationSharesPort {
  Set<Long> sharedDiaryIds(Long memberId, Long petId, List<Long> diaryIds);
}
