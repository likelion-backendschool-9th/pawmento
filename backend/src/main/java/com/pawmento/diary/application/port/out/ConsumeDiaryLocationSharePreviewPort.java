package com.pawmento.diary.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface ConsumeDiaryLocationSharePreviewPort {
  boolean consume(Long memberId, Long petId, UUID token, String roster, String version, Instant now);
}
