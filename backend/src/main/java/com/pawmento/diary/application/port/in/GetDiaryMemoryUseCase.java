package com.pawmento.diary.application.port.in;

import java.util.Optional;

public interface GetDiaryMemoryUseCase {
  /** 그 아이의 다이어리가 아니거나 지워졌으면 비어 있다. */
  Optional<GetDiaryMemoryResult> get(GetDiaryMemoryQuery query);
}
