package com.pawmento.media.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface MediaAssetLocationJpaRepository
    extends JpaRepository<MediaAssetLocationJpaEntity, Long> {

  // 조회한 뒤 철회·재업로드로 동의 차수가 바뀌었거나 이미 주소가 있으면 바꾸지 않는다 (#678-R3)
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "update MediaAssetLocationJpaEntity l set l.placeName = :placeName"
          + " where l.assetId = :assetId and l.consentRevision = :consentRevision"
          + " and l.placeName is null")
  int savePlaceName(
      @Param("assetId") Long assetId,
      @Param("consentRevision") long consentRevision,
      @Param("placeName") String placeName);
}
