package com.pawmento.diary.application.port.out;

import java.util.*;

public interface DiaryAttachmentsPort {
  Map<Long, List<Long>> findAll(List<Long> diaryIds);

  void replace(Long diaryId, List<Long> assetIds);

  List<Long> autoLinkedDiaryIds(Long petId, Long assetId);

  boolean existsByAssetId(Long assetId);

  long countByAssetId(Long assetId);

  default List<Long> find(Long diaryId) {
    return findAll(List.of(diaryId)).getOrDefault(diaryId, List.of());
  }
}
