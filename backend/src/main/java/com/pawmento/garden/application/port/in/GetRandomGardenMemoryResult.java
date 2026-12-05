package com.pawmento.garden.application.port.in;

import java.time.LocalDate;

// candidates는 제외 전 후보 수다. 후보가 없거나 고른 기억이 그 사이에 지워졌으면 memory가 null이다 (#692-R4)
public record GetRandomGardenMemoryResult(int candidates, Memory memory) {
  public record Memory(
      String type,
      Long id,
      String mode,
      String title,
      String excerpt,
      String authorName,
      LocalDate date,
      Long thumbnailAssetId,
      boolean hasAudio) {}
}
