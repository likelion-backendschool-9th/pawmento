package com.pawmento.map.application.port.in;

import java.util.List;

/** 부모가 없는 핀도 포함한다. 작성자 또는 철회 사진 하나, diaryId 커서 기준이다. */
public interface FindDiaryLocationErasureIdsUseCase {
  List<Long> find(Long authorId, Long sourceAssetId, long afterDiaryId, int limit);
}
