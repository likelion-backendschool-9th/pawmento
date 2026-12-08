package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.ListSharedDiaryLocationIdsQuery;
import com.pawmento.diary.application.port.in.ListSharedDiaryLocationIdsUseCase;
import com.pawmento.diary.application.port.out.CheckDiaryFamilyLocationSharingPort;
import com.pawmento.diary.application.port.out.LoadDiaryLocationSharesPort;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class ListSharedDiaryLocationIdsService implements ListSharedDiaryLocationIdsUseCase {
  private final CheckDiaryFamilyLocationSharingPort feature;
  private final LoadDiaryLocationSharesPort shares;

  @Override
  @Transactional(readOnly = true)
  public Set<Long> list(ListSharedDiaryLocationIdsQuery query) {
    if (!feature.enabled() || query.diaryIds().isEmpty()) return Set.of();
    return shares.sharedDiaryIds(query.memberId(), query.petId(), query.diaryIds());
  }
}
