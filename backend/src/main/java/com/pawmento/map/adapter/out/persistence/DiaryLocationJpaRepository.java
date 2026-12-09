package com.pawmento.map.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface DiaryLocationJpaRepository extends JpaRepository<DiaryLocationJpaEntity, Long> {

	Optional<DiaryLocationJpaEntity> findByDiaryId(Long diaryId);

  // 위치 공유 읽기용 뷰는 diary가 제공한다. 권한 조건을 페이지 한도보다 먼저 적용한다.
  @Query(value = """
      select l.* from diary_location l
      where l.pet_id = :petId
        and l.latitude between :minLatitude and :maxLatitude
        and l.longitude between :minLongitude and :maxLongitude
        and not exists (
          select 1 from location_revocation r
          where r.member_id = l.created_by and r.status = 'PROCESSING'
        )
        and (l.created_by = :viewerId or (:familySharing and case when :accountBased then
          diary_location_account_readable(l.diary_id, :consentVersion, cast(:historySince as timestamptz))
        else exists (
          select 1 from diary_location_share_read_access access
          where access.diary_id = l.diary_id and access.recipient_id = :viewerId
        ) end))
      order by l.id
      """, nativeQuery = true)
  List<DiaryLocationJpaEntity> findInArea(@Param("petId") Long petId, @Param("viewerId") Long viewerId,
      @Param("minLatitude") double minLatitude, @Param("minLongitude") double minLongitude,
      @Param("maxLatitude") double maxLatitude, @Param("maxLongitude") double maxLongitude,
      @Param("familySharing") boolean familySharing, @Param("accountBased") boolean accountBased,
      @Param("consentVersion") int consentVersion, @Param("historySince") String historySince, Pageable pageable);

  @Query("select l.diaryId from DiaryLocationJpaEntity l where l.diaryId > :afterId and "
      + "((:authorId is not null and l.createdBy=:authorId) or "
      + "(:assetId is not null and l.sourceAssetId=:assetId)) order by l.diaryId")
  List<Long> findErasureIds(@Param("authorId") Long authorId, @Param("assetId") Long assetId,
      @Param("afterId") long afterId, Pageable pageable);

}
