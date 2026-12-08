package com.pawmento.map.application.port.out;

import java.util.List;

import com.pawmento.map.domain.MapArea;
import com.pawmento.map.domain.DiaryLocation;

public interface LoadMapPinsPort {

	/**
	 * 접근이 확인된 반려동물 하나의 위치 중, 영역 안에 있는 것을 오래된 순(id 순)으로 돌려준다.
	 * authorId가 null이면 가족 전체, 값이 있으면 그 작성자만 조회한다. 서비스가 배포 설정으로 결정한다.
	 * 영역의 경계선 위에 있는 위치도 포함한다. 최대 limit개까지만 돌려준다.
	 */
  default List<DiaryLocation> loadInArea(Long petId, Long authorId, MapArea area, int limit) {
    return loadInArea(petId, authorId, area, 0L, limit);
  }

  List<DiaryLocation> loadInArea(Long petId, Long authorId, MapArea area, long afterId, int limit);

}
