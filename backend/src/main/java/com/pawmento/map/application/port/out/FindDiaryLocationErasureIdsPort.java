package com.pawmento.map.application.port.out;

import java.util.List;

public interface FindDiaryLocationErasureIdsPort {
  List<Long> findErasureIds(Long authorId, Long sourceAssetId, long afterDiaryId, int limit);
}
