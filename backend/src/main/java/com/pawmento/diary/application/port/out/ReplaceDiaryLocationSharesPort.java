package com.pawmento.diary.application.port.out;

import java.time.Instant;
import java.util.List;

public interface ReplaceDiaryLocationSharesPort {
  void replace(Long diaryId, List<Long> recipients, String version, Instant now);
}
