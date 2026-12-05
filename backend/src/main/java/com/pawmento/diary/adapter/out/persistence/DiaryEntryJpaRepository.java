package com.pawmento.diary.adapter.out.persistence;

import java.time.*;
import java.util.List;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface DiaryEntryJpaRepository extends JpaRepository<DiaryEntryJpaEntity, Long> {
  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("select e from DiaryEntryJpaEntity e where e.id=:id")
  java.util.Optional<DiaryEntryJpaEntity> findForUpdate(@Param("id") Long id);

  // 날짜·작성자 조건을 페이지와 count에서 동일하게 사용한다. native OFFSET은 int 범위를 넘는 유효 페이지도 처리한다.
  String FILTER =
      " where pet_id = :petId and (cast(:fromDate as date) is null or recorded_date >= :fromDate)"
          + " and (cast(:toDate as date) is null or recorded_date <= :toDate)"
          + " and (cast(:authorId as bigint) is null or created_by = :authorId)";

  @Query(
      value =
          "select * from diary_entries"
              + FILTER
              + " order by recorded_date desc, id desc limit :pageSize offset :offsetRows",
      nativeQuery = true)
  List<DiaryEntryJpaEntity> findPage(
      @Param("petId") Long petId,
      @Param("fromDate") LocalDate from,
      @Param("toDate") LocalDate to,
      @Param("authorId") Long authorId,
      @Param("pageSize") int size,
      @Param("offsetRows") long offset);

  @Query(value = "select count(*) from diary_entries" + FILTER, nativeQuery = true)
  long countEntries(
      @Param("petId") Long petId,
      @Param("fromDate") LocalDate from,
      @Param("toDate") LocalDate to,
      @Param("authorId") Long authorId);
  interface DayTotal {
    LocalDate getDate();

    long getTotal();
  }

  @Query(
      "select e.recordedDate as date, count(e) as total from DiaryEntryJpaEntity e where e.petId ="
          + " :petId and e.recordedDate >= :start and e.recordedDate < :before group by"
          + " e.recordedDate order by e.recordedDate")
  List<DayTotal> countDays(
      @Param("petId") Long petId,
      @Param("start") LocalDate start,
      @Param("before") LocalDate before);

  @Query(
      value =
          "select * from diary_entries e where e.pet_id = :petId and exists (select 1 from"
              + " diary_attachments a where a.diary_id = e.id) and (cast(:beforeDate as date) is"
              + " null or (e.recorded_date, e.id) < (cast(:beforeDate as date), cast(:beforeId as"
              + " bigint))) order by e.recorded_date desc, e.id desc limit :pageSize",
      nativeQuery = true)
  List<DiaryEntryJpaEntity> findAttached(
      @Param("petId") Long petId,
      @Param("beforeDate") LocalDate beforeDate,
      @Param("beforeId") Long beforeId,
      @Param("pageSize") int size);

  // 월·일 조건이라 (pet_id, recorded_date) 인덱스로 범위를 좁히지 못하고 아이 하나의 기록을 훑는다 (#692)
  @Query(
      value =
          "select * from diary_entries where pet_id = :petId and extract(month from recorded_date)"
              + " = :month and extract(day from recorded_date) = :day and extract(year from"
              + " recorded_date) < :year order by recorded_date desc, id desc limit :pageSize",
      nativeQuery = true)
  List<DiaryEntryJpaEntity> findOnThisDay(
      @Param("petId") Long petId,
      @Param("year") int year,
      @Param("month") int month,
      @Param("day") int day,
      @Param("pageSize") int size);

  boolean existsByPetId(Long petId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      "update DiaryEntryJpaEntity e set e.title = :title, e.content = :content, e.recordedDate ="
          + " :date, e.updatedAt = :now, e.locationMode=:locationMode,"
          + " e.locationLatitude=:latitude, e.locationLongitude=:longitude,"
          + " e.locationSourceAssetId=:sourceAssetId, e.locationConsentRevision=:consentRevision,"
          + " e.locationPlaceName=:placeName, e.version = e.version + 1 where e.id = :id and"
          + " e.version = :version")
  int updateVersion(
      @Param("id") Long id,
      @Param("version") Long version,
      @Param("content") String content,
      @Param("title") String title,
      @Param("date") LocalDate date,
      @Param("now") Instant now,
      @Param("locationMode") com.pawmento.diary.domain.DiaryLocationIntent.Mode locationMode,
      @Param("latitude") Double latitude,
      @Param("longitude") Double longitude,
      @Param("placeName") String placeName,
      @Param("sourceAssetId") Long sourceAssetId,
      @Param("consentRevision") Long consentRevision);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("delete from DiaryEntryJpaEntity e where e.id = :id and e.version = :version")
  int deleteVersion(@Param("id") Long id, @Param("version") Long version);

  @Query("select e.id from DiaryEntryJpaEntity e where e.createdBy = :memberId order by e.id")
  List<Long> findIdsByCreatedBy(@Param("memberId") Long memberId);

  @Query("select e.id from DiaryEntryJpaEntity e where e.petId = :petId order by e.id")
  List<Long> findIdsByPetId(@Param("petId") Long petId);
  @Query("select e.id from DiaryEntryJpaEntity e where e.id > :afterId and "
      + "((:authorId is not null and e.createdBy=:authorId) or "
      + "(:assetId is not null and e.locationSourceAssetId=:assetId)) order by e.id")
  List<Long> findLocationErasureIds(@Param("authorId") Long authorId, @Param("assetId") Long assetId,
      @Param("afterId") long afterId, org.springframework.data.domain.Pageable pageable);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("update DiaryEntryJpaEntity e set e.locationMode=:none, "
      + "e.locationLatitude=null, e.locationLongitude=null, e.locationPlaceName=null, "
      + "e.locationSourceAssetId=null, e.locationConsentRevision=null, e.updatedAt=:now, e.version=e.version+1 "
      + "where e.id=:id and e.version=:version")
  int clearLocation(@Param("id") Long id, @Param("version") Long version, @Param("now") Instant now,
      @Param("none") com.pawmento.diary.domain.DiaryLocationIntent.Mode none);

}
