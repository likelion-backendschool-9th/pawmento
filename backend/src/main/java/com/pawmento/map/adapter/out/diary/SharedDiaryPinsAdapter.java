package com.pawmento.map.adapter.out.diary;

import com.pawmento.diary.application.port.in.ListSharedDiaryLocationIdsQuery;
import com.pawmento.diary.application.port.in.ListSharedDiaryLocationIdsUseCase;
import com.pawmento.map.application.port.out.LoadSharedDiaryPinsPort;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class SharedDiaryPinsAdapter implements LoadSharedDiaryPinsPort {
  private final ListSharedDiaryLocationIdsUseCase shares;

  @Override
  public Set<Long> sharedDiaryIds(Long memberId, Long petId, List<Long> diaryIds) {
    return shares.list(new ListSharedDiaryLocationIdsQuery(memberId, petId, diaryIds));
  }
}
