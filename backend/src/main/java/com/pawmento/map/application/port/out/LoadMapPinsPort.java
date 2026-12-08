package com.pawmento.map.application.port.out;

import java.util.List;

import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.DiaryLocation;

public interface LoadMapPinsPort {

  /** 현재 가족 접근이 확인된 회원에게 보이는 핀만 id 순으로 최대 limit개 읽는다. */
  List<DiaryLocation> loadInArea(Long petId, Long viewerId, MapArea area, boolean familySharing, int limit);
}
