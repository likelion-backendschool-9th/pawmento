package com.pawmento.diary.application.port.in;

import com.pawmento.diary.domain.exception.InvalidDiaryQueryException;

/** 내부 작업 전용. 작성자 또는 호출자가 철회 대상으로 확정한 사진 하나로 찾는다. */
public record ListDiaryLocationErasureTargetsQuery(
    Long authorId, Long sourceAssetId, long afterDiaryId, int limit) {
  public ListDiaryLocationErasureTargetsQuery {
    if ((authorId == null) == (sourceAssetId == null)
        || (authorId != null && authorId <= 0)
        || (sourceAssetId != null && sourceAssetId <= 0)
        || afterDiaryId < 0 || limit < 1 || limit > 100)
      throw new InvalidDiaryQueryException();
  }
}
