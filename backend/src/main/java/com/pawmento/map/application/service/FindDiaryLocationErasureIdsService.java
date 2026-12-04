package com.pawmento.map.application.service;

import com.pawmento.map.application.exception.DiaryLocationContractViolation;
import com.pawmento.map.application.port.in.FindDiaryLocationErasureIdsUseCase;
import com.pawmento.map.application.port.out.FindDiaryLocationErasureIdsPort;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FindDiaryLocationErasureIdsService implements FindDiaryLocationErasureIdsUseCase {
  private final FindDiaryLocationErasureIdsPort pins;

  @Override
  @Transactional(readOnly = true)
  public List<Long> find(Long authorId, Long sourceAssetId, long afterDiaryId, int limit) {
    if ((authorId == null) == (sourceAssetId == null)
        || (authorId != null && authorId <= 0) || (sourceAssetId != null && sourceAssetId <= 0)
        || afterDiaryId < 0 || limit < 1 || limit > 100) throw new DiaryLocationContractViolation();
    return pins.findErasureIds(authorId, sourceAssetId, afterDiaryId, limit);
  }
}
