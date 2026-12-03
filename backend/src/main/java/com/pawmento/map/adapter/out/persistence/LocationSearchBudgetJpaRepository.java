package com.pawmento.map.adapter.out.persistence;

import com.pawmento.map.domain.LocationSearchBudgetPolicy.*;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

interface LocationSearchBudgetJpaRepository extends JpaRepository<LocationSearchBudgetJpaEntity, Long> {
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
      select b from LocationSearchBudgetJpaEntity b
      where b.scope = :scope and b.subjectId = :subjectId and b.period = :period and b.periodStart = :start
      """)
  Optional<LocationSearchBudgetJpaEntity> lockWindow(@Param("scope") Scope scope,
      @Param("subjectId") long subjectId, @Param("period") Period period, @Param("start") Instant start);

  @Modifying
  @Query("delete from LocationSearchBudgetJpaEntity b where b.scope = :scope and b.subjectId = :memberId")
  int deleteOfMember(@Param("scope") Scope scope, @Param("memberId") Long memberId);

  @Modifying
  @Query("delete from LocationSearchBudgetJpaEntity b where b.period = :period and b.periodStart <= :cutoff")
  int deleteExpired(@Param("period") Period period, @Param("cutoff") Instant cutoff);
}
