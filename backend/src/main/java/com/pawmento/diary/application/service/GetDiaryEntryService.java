package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GetDiaryEntryService implements GetDiaryEntryUseCase {
  private final DiaryEntryReader reader;
  private final DiaryFamilyViews familyViews;

  // 조회는 Reader의 읽기 전용 트랜잭션으로 끝내고, 그 뒤 응답 전에 다른 가족의 위치를 보여 준 사실을 남긴다.
  // 읽기 트랜잭션 안에서 남기면 커넥션을 하나 더 쥔다 (#510-R3, #510-S6)
  @Override
  public GetDiaryEntryResult get(GetDiaryEntryQuery c) {
    var result = reader.one(c);
    familyViews.record(c.memberId(), List.of(result));
    return result;
  }
}
