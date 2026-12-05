package com.pawmento.garden.application.port.out;

import com.pawmento.garden.domain.GardenMemory;
import java.util.Optional;

public interface LoadQuestionAnswerMemoryPort {
  /** 그 아이의 답변이 아니거나 지워졌으면 비어 있다. */
  Optional<GardenMemory> answer(Long memberId, Long petId, Long answerId);
}
