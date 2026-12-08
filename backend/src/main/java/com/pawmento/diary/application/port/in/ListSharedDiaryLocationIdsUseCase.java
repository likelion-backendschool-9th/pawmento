package com.pawmento.diary.application.port.in;

import java.util.Set;

public interface ListSharedDiaryLocationIdsUseCase {
  Set<Long> list(ListSharedDiaryLocationIdsQuery query);
}
