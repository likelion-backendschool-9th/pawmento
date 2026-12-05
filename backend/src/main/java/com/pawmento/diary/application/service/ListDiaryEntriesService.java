package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ListDiaryEntriesService implements ListDiaryEntriesUseCase {
  private final DiaryEntryReader reader;
  private final DiaryFamilyViews familyViews;

  // 조회는 Reader의 트랜잭션(목록과 개수를 같은 시점으로)으로 끝내고, 그 뒤 응답 전에 다른 가족의 위치를 보여 준 사실을 남긴다 (#510-R3, #510-S6)
  @Override
  public ListDiaryEntriesResult list(ListDiaryEntriesQuery query) {
    var listed = reader.page(query);
    familyViews.record(query.memberId(), listed.items());
    return listed;
  }
}
