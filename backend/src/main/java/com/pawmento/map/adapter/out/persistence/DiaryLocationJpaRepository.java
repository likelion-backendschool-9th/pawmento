package com.pawmento.map.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface DiaryLocationJpaRepository extends JpaRepository<DiaryLocationJpaEntity, Long> {

	Optional<DiaryLocationJpaEntity> findByDiaryId(Long diaryId);

	// 인덱스(pet_id, latitude, longitude): 현재 가족 권한은 서비스에서 확인한다.
	@Query("""
			select l from DiaryLocationJpaEntity l
			where l.petId = :petId and l.id > :afterId and (:authorId is null or l.createdBy = :authorId)
			  and l.latitude between :minLatitude and :maxLatitude
			  and l.longitude between :minLongitude and :maxLongitude
			order by l.id
			""")
	List<DiaryLocationJpaEntity> findInArea(@Param("petId") Long petId, @Param("authorId") Long authorId,
			@Param("minLatitude") double minLatitude, @Param("minLongitude") double minLongitude,
			@Param("maxLatitude") double maxLatitude, @Param("maxLongitude") double maxLongitude,
      @Param("afterId") long afterId, Pageable pageable);

  @Query("select l.diaryId from DiaryLocationJpaEntity l where l.diaryId > :afterId and "
      + "((:authorId is not null and l.createdBy=:authorId) or "
      + "(:assetId is not null and l.sourceAssetId=:assetId)) order by l.diaryId")
  List<Long> findErasureIds(@Param("authorId") Long authorId, @Param("assetId") Long assetId,
      @Param("afterId") long afterId, Pageable pageable);

}
