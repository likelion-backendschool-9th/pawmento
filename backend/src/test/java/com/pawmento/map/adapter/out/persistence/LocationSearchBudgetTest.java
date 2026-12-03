package com.pawmento.map.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.map.application.exception.LocationSearchLimitExceededException;
import com.pawmento.map.domain.LocationSearchBudgetPolicy;
import com.pawmento.map.domain.LocationSearchBudgetPolicy.*;
import com.pawmento.map.application.service.CleanupLocationSearchBudgetsService;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LocationSearchBudgetTest {
  @Autowired LocationSearchBudgetJpaRepository repository;
  @Autowired PlatformTransactionManager manager;
  private static final Instant NOW = Instant.parse("2026-12-03T14:59:59.100Z");

  @BeforeEach void clear() { repository.deleteAllInBatch(); }
  private LocationSearchBudgetJpaAdapter adapter() { return new LocationSearchBudgetJpaAdapter(repository, manager); }

  @Test
  @DisplayName("#585-S2 [동시성] 독립 인스턴스의 최초 예약 경합과 회원·서비스 분/일 제한은 전체 카운터를 원자적으로 적용한다")
  void concurrentReservations() throws Exception {
    Instant now = NOW.minusSeconds(60);
    var policy = new LocationSearchBudgetPolicy(3, 5, 8);
    var first = adapter();
    var second = adapter();
    var pool = Executors.newFixedThreadPool(4);
    try {
      var start = new CountDownLatch(1);
      var results = new ArrayList<Future<Boolean>>();
      for (int i = 0; i < 10; i++) {
        var current = i % 2 == 0 ? first : second;
        results.add(pool.submit(() -> {
          start.await();
          try { current.reserve(1L, policy, now); return true; }
          catch (LocationSearchLimitExceededException rejected) { return false; }
        }));
      }
      start.countDown();
      int accepted = 0;
      for (var result : results) if (result.get(30, TimeUnit.SECONDS)) accepted++;
      assertThat(accepted).isEqualTo(3);
      assertThat(repository.findAll()).hasSize(3).allSatisfy(row -> assertThat(row.usedCount).isEqualTo(3));
      first.reserve(2L, policy, now);
      second.reserve(2L, policy, now);
      assertThatThrownBy(() -> first.reserve(3L, policy, now)).isInstanceOf(LocationSearchLimitExceededException.class);
      assertThat(repository.findAll()).noneMatch(row -> row.scope == Scope.MEMBER && row.subjectId == 3);
      assertThat(repository.findAll().stream().filter(row -> row.scope == Scope.SERVICE))
          .allSatisfy(row -> assertThat(row.usedCount).isEqualTo(5));
      Instant nextMinute = now.plusSeconds(1);
      for (int i = 0; i < 3; i++) first.reserve(1L, policy, nextMinute);
      assertThatThrownBy(() -> second.reserve(1L, policy, nextMinute))
          .isInstanceOfSatisfying(LocationSearchLimitExceededException.class,
              error -> assertThat(error.getRetryAfter()).isEqualTo(Duration.between(nextMinute, Instant.parse("2026-12-03T15:00:00Z"))));
    } finally {
      pool.shutdownNow();
      assertThat(pool.awaitTermination(30, TimeUnit.SECONDS)).isTrue();
    }
  }

  @Test
  @DisplayName("#585-S2 UTC 분·서울 날짜 경계와 최장 대기 시간, 상위 트랜잭션 롤백 뒤 예약 커밋을 보존한다")
  void boundariesAndIndependentCommit() {
    var policy = new LocationSearchBudgetPolicy(1, 1, 1);
    var windows = policy.windows(7L, NOW);
    assertThat(windows.get(0).start()).isEqualTo(Instant.parse("2026-12-02T15:00:00Z"));
    assertThat(windows.get(0).end()).isEqualTo(Instant.parse("2026-12-03T15:00:00Z"));
    assertThat(windows.get(1).start()).isEqualTo(Instant.parse("2026-12-03T14:59:00Z"));
    var adapter = adapter();
    assertThatThrownBy(() -> new TransactionTemplate(manager).executeWithoutResult(status -> {
      adapter.reserve(7L, policy, NOW);
      throw new IllegalStateException("outer transaction failed after reservation");
    })).isInstanceOf(IllegalStateException.class);
    assertThat(repository.findAll()).hasSize(3).allSatisfy(row -> assertThat(row.usedCount).isEqualTo(1));
    assertThatThrownBy(() -> adapter.reserve(7L, policy, NOW))
        .isInstanceOfSatisfying(LocationSearchLimitExceededException.class,
            error -> assertThat(error.getRetryAfter()).isEqualTo(Duration.ofMillis(900)));
    adapter.reserve(7L, policy, Instant.parse("2026-12-03T15:00:00Z"));
    for (long[] values : new long[][] {{0,1,1}, {1,0,1}, {1,1,-1}}) {
      assertThatThrownBy(() -> new LocationSearchBudgetPolicy(values[0],values[1],values[2]))
          .isInstanceOf(IllegalArgumentException.class);
    }
  }

  @Test
  @DisplayName("#585-S3 직접 만료 정리는 만료 후 24시간 행만 지워 48시간 내 제거하고 유효 구간을 보존한다")
  void directCleanup() {
    var adapter = adapter();
    var policy = new LocationSearchBudgetPolicy(10,10,10);
    adapter.reserve(1L, policy, NOW);
    Instant later = NOW.plus(Duration.ofHours(25));
    adapter.reserve(2L, policy, later);
    var cleanup = new CleanupLocationSearchBudgetsService(adapter, Clock.fixed(later, ZoneOffset.UTC));
    assertThat(cleanup.cleanup()).isEqualTo(3);
    assertThat(repository.findAll()).hasSize(3).allSatisfy(row -> {
      assertThat(row.periodStart).isAfter(NOW);
      assertThat(row.usedCount).isEqualTo(1);
    });
    assertThat(cleanup.cleanup()).isZero();
  }
}
