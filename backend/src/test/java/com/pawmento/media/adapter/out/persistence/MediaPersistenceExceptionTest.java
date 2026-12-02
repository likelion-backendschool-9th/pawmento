package com.pawmento.media.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.pawmento.media.application.exception.*;
import com.pawmento.media.domain.MediaAsset;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class MediaPersistenceExceptionTest {
  private final MediaAssetJpaRepository repository = mock(MediaAssetJpaRepository.class);
  private final MediaPersistenceAdapter adapter =
      new MediaPersistenceAdapter(
          repository,
          mock(EntityManager.class),
          mock(MediaValidationJobJpaRepository.class),
          com.pawmento.media.domain.MediaPolicy.defaults(),
          mock(MediaAssetLocationJpaRepository.class));

  @Test
  @DisplayName("#33-S16 [장애] 일시 DB 장애만 재시도 예외로 분류하고 원인과 원래 오류를 보존한다")
  void classifiesDatabaseFailures() {
    var unavailable = new DataAccessResourceFailureException("internal database details");
    doThrow(unavailable).when(repository).findById(1L);
    assertThatThrownBy(() -> adapter.findById(1L))
        .isInstanceOf(MediaPersistenceUnavailableException.class)
        .hasCause(unavailable)
        .hasMessageNotContaining("internal database details");

    for (RuntimeException original :
        new RuntimeException[] {
          new org.springframework.dao.DataIntegrityViolationException("constraint failure"),
          new org.springframework.jdbc.BadSqlGrammarException(
              "query", "sql", new java.sql.SQLException()),
          new org.springframework.dao.InvalidDataAccessApiUsageException("bad call")
        }) {
      doThrow(original).when(repository).findById(1L);
      assertThatThrownBy(() -> adapter.findById(1L))
          .as("%s", original.getClass().getSimpleName())
          .isSameAs(original);
    }
    for (RuntimeException original :
        new RuntimeException[] {
          new org.springframework.dao.QueryTimeoutException("timeout"),
          new jakarta.persistence.PersistenceException(
              new java.sql.SQLTransientConnectionException("connection")),
          new jakarta.persistence.LockTimeoutException("lock timeout")
        }) {
      doThrow(original).when(repository).findById(1L);
      assertThatThrownBy(() -> adapter.findById(1L))
          .as("%s", original.getClass().getSimpleName())
          .isInstanceOf(MediaPersistenceUnavailableException.class)
          .hasCause(original);
    }

    for (String state :
        new String[] {"08006", "40001", "40P01", "55P03", "57014", "23514", "42601"}) {
      var sql = new java.sql.SQLException("database failure", state);
      var failure =
          new org.springframework.transaction.TransactionSystemException(
              "commit failed", new jakarta.persistence.RollbackException(sql));
      assertThat(adapter.isTransientFailure(failure))
          .as("SQLState %s", state)
          .isEqualTo(!state.equals("23514") && !state.equals("42601"));
    }

    var programmingError = new IllegalArgumentException("unexpected bug");
    doThrow(programmingError).when(repository).findById(1L);
    assertThatThrownBy(() -> adapter.findById(1L)).isSameAs(programmingError);
  }

  @Test
  @DisplayName("#33-S4 [동시성] 낙관적 잠금 실패는 상태 충돌 예외로 변환한다")
  void concurrentChange() {
    var original = new ObjectOptimisticLockingFailureException(MediaAssetJpaEntity.class, 1L);
    when(repository.saveAndFlush(any())).thenThrow(original);
    var asset =
        MediaAsset.create(
            1L,
            2L,
            "DIARY_ATTACHMENT",
            "a.png",
            "image/png",
            1,
            UUID.randomUUID().toString(),
            Instant.now());
    assertThatThrownBy(() -> adapter.save(asset))
        .isInstanceOf(MediaConcurrentModificationException.class)
        .hasCause(original);
  }
}
