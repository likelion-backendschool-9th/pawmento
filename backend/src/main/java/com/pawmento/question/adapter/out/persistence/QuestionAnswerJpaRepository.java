package com.pawmento.question.adapter.out.persistence;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface QuestionAnswerJpaRepository extends JpaRepository<QuestionAnswerJpaEntity, Long> {
  @EntityGraph(attributePaths = "prompt")
  Optional<QuestionAnswerJpaEntity> findByIdAndPetId(Long id, Long petId);

  boolean existsByPrompt_IdAndAuthorMemberId(Long promptId, Long authorMemberId);

  boolean existsByPetId(Long petId);

  @Query("select a.id from QuestionAnswerJpaEntity a where a.petId = :petId order by a.id")
  List<Long> findIdsByPetId(@Param("petId") Long petId);

  // 관리자 첫 기록 집계: 저장 시각 구간의 작성자. 모드를 가리지 않는다 (#802-S1)
  @Query(
      "select distinct a.authorMemberId from QuestionAnswerJpaEntity a"
          + " where a.answeredAt >= :from and a.answeredAt < :toExclusive"
          + " order by a.authorMemberId")
  List<Long> findAuthorsAnsweredBetween(
      @Param("from") Instant from, @Param("toExclusive") Instant toExclusive);

  // 관리자 첫 기록 집계: 작성자별 가장 이른 저장 시각. 모드를 가리지 않는다 (#802-S2)
  @Query(
      "select a.authorMemberId as memberId, min(a.answeredAt) as firstSavedAt"
          + " from QuestionAnswerJpaEntity a where a.authorMemberId in :memberIds"
          + " group by a.authorMemberId")
  List<QuestionAnswerAuthorFirstSave> findFirstSaves(@Param("memberIds") List<Long> memberIds);

  // PostgreSQL OFFSET accepts long offsets, including valid pages beyond JPA's int limit.
  String FILTER =
      " where pet_id=:petId"
          + " and (cast(:mode as varchar) is null or mode=:mode)"
          + " and (cast(:promptId as bigint) is null or prompt_id=:promptId)"
          + " and (cast(:author as bigint) is null or author_member_id=:author)"
          + " and (cast(:fromDate as date) is null or answered_date>=:fromDate)"
          + " and (cast(:toDate as date) is null or answered_date<=:toDate)";

  @Query(
      value =
          "select id from question_answer"
              + FILTER
              + " order by answered_at desc,id desc limit :pageSize offset :offsetRows",
      nativeQuery = true)
  List<Long> findPageIds(
      @Param("petId") Long petId,
      @Param("mode") String mode,
      @Param("promptId") Long promptId,
      @Param("author") Long author,
      @Param("fromDate") LocalDate from,
      @Param("toDate") LocalDate to,
      @Param("pageSize") int size,
      @Param("offsetRows") long offset);

  @EntityGraph(attributePaths = "prompt")
  List<QuestionAnswerJpaEntity> findByIdInOrderByAnsweredAtDescIdDesc(List<Long> ids);

  @Query(value = "select count(*) from question_answer" + FILTER, nativeQuery = true)
  long countEntries(
      @Param("petId") Long petId,
      @Param("mode") String mode,
      @Param("promptId") Long promptId,
      @Param("author") Long author,
      @Param("fromDate") LocalDate from,
      @Param("toDate") LocalDate to);

  @Modifying(flushAutomatically = true)
  @Query(
      "update QuestionAnswerJpaEntity a set"
          + " a.content=:content,a.updatedAt=:updatedAt,a.version=a.version+1 where a.id=:id and"
          + " a.version=:version")
  int updateVersion(
      @Param("id") Long id,
      @Param("version") long version,
      @Param("content") String content,
      @Param("updatedAt") java.time.Instant updatedAt);
}
