package com.pawmento.diary.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface DiaryLocationWriteProofPort {
  UUID issue(Long memberId, Long petId, int version, long revision, UUID token, Instant now,
      Instant expiresAt);

  boolean valid(Long memberId, Long petId, int version, long revision, UUID token, Instant now);

  void record(Long diaryId, int version, long revision, Instant savedAt);

  void clear(Long diaryId);
}
