package com.pawmento.diary.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface DiaryLocationErasurePort {
  record Row(Long diaryId, Long petId, Long createdBy, Long version, Long sourceAssetId, boolean legacy, boolean hasLocation) {}

  List<Long> findIds(Long authorId, Long sourceAssetId, long afterDiaryId, int limit);
  Optional<Row> inspectForErasure(Long diaryId);
  Optional<Row> lockForErasure(Long diaryId);
  void clear(Long diaryId, Long version, Instant now);
}
