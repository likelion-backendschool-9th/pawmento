package com.pawmento.map.application.port.out;

import java.util.List;
import java.util.Set;

public interface LoadSharedDiaryPinsPort {
  Set<Long> sharedDiaryIds(Long memberId, Long petId, List<Long> diaryIds);
}
