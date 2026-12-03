package com.pawmento.map.adapter.out.persistence;

import com.pawmento.map.application.exception.*;
import com.pawmento.map.application.port.out.*;
import com.pawmento.map.domain.LocationSearchBudgetPolicy;
import com.pawmento.map.domain.LocationSearchBudgetPolicy.Period;
import java.time.*;
import java.util.ArrayList;
import java.util.Objects;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** 예약의 커밋/롤백 경계만 관리한다. 검색어·키·공급자 결과는 받거나 보관하지 않는다. */
@Component
class LocationSearchBudgetJpaAdapter implements ReserveLocationSearchBudgetPort, DeleteExpiredLocationSearchBudgetsPort {
  private final LocationSearchBudgetJpaRepository repository;
  private final TransactionTemplate transaction;

  LocationSearchBudgetJpaAdapter(LocationSearchBudgetJpaRepository repository, PlatformTransactionManager manager) {
    this.repository = repository;
    transaction = new TransactionTemplate(manager);
    transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    transaction.setTimeout(5);
  }

  public void reserve(long memberId, LocationSearchBudgetPolicy policy, Instant now) {
    var windows = Objects.requireNonNull(policy).windows(memberId, Objects.requireNonNull(now));
    MapPersistenceOperations.execute(() -> {
      for (int attempt = 0; attempt < 2; attempt++) {
        try {
          transaction.executeWithoutResult(status -> {
            var rows = new ArrayList<LocationSearchBudgetJpaEntity>();
            Duration wait = Duration.ZERO;
            // 모든 인스턴스가 SERVICE 일 → SERVICE 분 → MEMBER 분 순서로 잠근다.
            for (var window : windows) {
              var row = repository.lockWindow(window.scope(), window.subjectId(), window.period(), window.start())
                  .orElseGet(() -> repository.saveAndFlush(new LocationSearchBudgetJpaEntity(window)));
              rows.add(row);
              if (row.usedCount >= window.limit()) {
                Duration remaining = Duration.between(now, window.end());
                if (remaining.compareTo(wait) > 0) wait = remaining;
              }
            }
            if (!wait.isZero()) throw new LocationSearchLimitExceededException(wait);
            rows.forEach(row -> row.usedCount++);
          });
          return;
        } catch (RuntimeException failure) {
          if (!isWindowCreationConflict(failure)) throw failure;
          // 유일 키 경합만 전체 롤백 뒤 새 트랜잭션으로 한 번 재시도한다.
          if (attempt == 1) throw new LocationSearchBudgetUnavailableException(failure);
        }
      }
    }, LocationSearchBudgetUnavailableException::new);
  }

  public int deleteExpired(Instant now) {
    Objects.requireNonNull(now);
    // 만료 후 24시간의 여유를 둔다. 일 구간은 서울 기준이며 길이는 24시간이다.
    return MapPersistenceOperations.execute(() -> transaction.execute(status ->
        repository.deleteExpired(Period.MINUTE, now.minus(Duration.ofHours(24)).minusSeconds(60))
        + repository.deleteExpired(Period.DAY, now.minus(Duration.ofHours(48)))),
        LocationSearchBudgetUnavailableException::new);
  }

  private boolean isWindowCreationConflict(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation)
        return LocationSearchBudgetJpaEntity.UNIQUE_WINDOW.equals(violation.getConstraintName())
            && "23505".equals(violation.getSQLState());
      if (cause.getCause() == cause) break;
    }
    return false;
  }
}
