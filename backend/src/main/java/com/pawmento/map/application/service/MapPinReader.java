package com.pawmento.map.application.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.in.ListMapPinsQuery;
import com.pawmento.map.application.port.out.CheckMapPinReadAccessPort;
import com.pawmento.map.application.port.out.LoadMapPinsPort;
import com.pawmento.map.application.port.out.LoadSharedDiaryPinsPort;
import com.pawmento.map.domain.DiaryLocation;
import com.pawmento.map.domain.MapArea;

import lombok.RequiredArgsConstructor;

// 핀 조회의 읽기 부분. 접근 확인과 핀 읽기를 같은 읽기 트랜잭션에서 하고, 가족 위치 확인자료는 이 트랜잭션이 끝난 뒤
// 서비스가 남긴다 (#510-S6)
@Component
@RequiredArgsConstructor
class MapPinReader {

	private final LoadMapPinsPort loadMapPinsPort;

	private final CheckMapPinReadAccessPort access;

	private final LoadSharedDiaryPinsPort shares;

  @Transactional(readOnly = true)
  List<DiaryLocation> load(ListMapPinsQuery query, MapArea area, boolean familySharing, int limit) {
    access.requireAccess(query.memberId(), query.petId());
    if (!familySharing)
      return loadMapPinsPort.loadInArea(query.petId(), query.memberId(), area, limit);

    // 보이지 않는 핀이 결과 한도나 truncated에 포함되지 않도록 공개 판정 뒤에 센다.
    long afterId = 0;
    var visible = new ArrayList<DiaryLocation>();
    while (visible.size() < limit) {
      var page = loadMapPinsPort.loadInArea(query.petId(), null, area, afterId, limit);
      var shared = shares.sharedDiaryIds(query.memberId(), query.petId(), page.stream()
          .filter(pin -> !pin.getCreatedBy().equals(query.memberId()))
          .map(DiaryLocation::getDiaryId).toList());
      for (var pin : page) {
        if (pin.getCreatedBy().equals(query.memberId()) || shared.contains(pin.getDiaryId()))
          visible.add(pin);
        if (visible.size() == limit) return visible;
      }
      if (page.size() < limit) return visible;
      afterId = page.getLast().getId();
    }
    return visible;
  }

}
