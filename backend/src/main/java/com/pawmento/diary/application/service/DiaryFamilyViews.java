package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.GetDiaryEntryResult;
import com.pawmento.diary.application.port.out.RecordDiaryLocationUsagePort;
import com.pawmento.diary.application.port.out.RecordDiaryLocationUsagePort.ViewedLocation;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 조회 결과에 담긴 다른 가족의 다이어리 위치를 확인자료로 남긴다. 상세와 목록이 조회 트랜잭션을 끝낸 뒤 응답 전에 부른다 (#510-S6)
@Component
@RequiredArgsConstructor
class DiaryFamilyViews {
  private final RecordDiaryLocationUsagePort usage;

  // 위치가 담긴 남의 일기만 남긴다. 같은 주인·출처는 한 번만 보낸다.
  // 가족 공유가 꺼져 있으면 결과에 남의 위치가 담기지 않아 부르지 않는다
  void record(Long viewerId, List<GetDiaryEntryResult> results) {
    var viewed =
        results.stream()
            .filter(result -> result.location() != null && result.location().latitude() != null)
            .filter(result -> !result.createdBy().equals(viewerId))
            .map(result -> new ViewedLocation(result.createdBy(), "AUTO".equals(result.location().mode())))
            .distinct()
            .toList();
    if (!viewed.isEmpty()) usage.recordFamilyView(viewerId, viewed);
  }
}
