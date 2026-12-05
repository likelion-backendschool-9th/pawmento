package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListDiaryMemoryIdsService implements ListDiaryMemoryIdsUseCase {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntryIdsPort ids;

  @Override
  @Transactional(readOnly = true)
  public ListDiaryMemoryIdsResult list(ListDiaryMemoryIdsQuery query) {
    access.requireAccess(query.memberId(), query.petId());
    return new ListDiaryMemoryIdsResult(ids.entryIds(query.petId()));
  }
}
