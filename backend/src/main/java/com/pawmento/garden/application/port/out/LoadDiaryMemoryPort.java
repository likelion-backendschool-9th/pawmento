package com.pawmento.garden.application.port.out;

import com.pawmento.garden.domain.GardenMemory;
import java.util.Optional;

public interface LoadDiaryMemoryPort {
  /** 그 아이의 다이어리가 아니거나 지워졌으면 비어 있다. */
  Optional<GardenMemory> diary(Long memberId, Long petId, Long diaryId);
}
