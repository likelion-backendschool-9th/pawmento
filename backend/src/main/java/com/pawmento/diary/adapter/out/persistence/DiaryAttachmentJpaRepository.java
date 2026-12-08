package com.pawmento.diary.adapter.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface DiaryAttachmentJpaRepository
    extends JpaRepository<DiaryAttachmentJpaEntity, DiaryAttachmentId> {
  @Query(
      "select a from DiaryAttachmentJpaEntity a where a.id.diaryId in :ids order by"
          + " a.id.diaryId,a.sortOrder")
  List<DiaryAttachmentJpaEntity> findForParents(@Param("ids") List<Long> ids);

  void deleteById_DiaryId(Long parentId);

  @Query(
      "select e.id from DiaryEntryJpaEntity e,DiaryAttachmentJpaEntity a where e.id=a.id.diaryId"
          + " and e.petId=:petId and a.id.assetId=:assetId and e.locationMode='AUTO' order by e.id")
  List<Long> autoLinkedDiaryIds(@Param("petId") Long petId, @Param("assetId") Long assetId);

  boolean existsById_AssetId(Long assetId);

  long countById_AssetId(Long assetId);
}
