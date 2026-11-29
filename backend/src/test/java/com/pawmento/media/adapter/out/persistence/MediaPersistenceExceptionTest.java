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
  @DisplayName("#33-S16 DB 장애는 어댑터에서 애플리케이션 예외로 바꾸고 원인을 보존한다")
  void databaseFailure() {
    var original = new DataAccessResourceFailureException("internal database details");
    doThrow(original).when(repository).findById(1L);
    assertThatThrownBy(() -> adapter.findById(1L))
        .isInstanceOf(MediaPersistenceUnavailableException.class)
        .hasCause(original)
        .hasMessageNotContaining("internal database details");
  }

  @Test
  @DisplayName("#33-S4 낙관적 잠금 실패는 상태 충돌 예외로 변환한다")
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

  @Test
  @DisplayName("#33-S16 일시 장애만 503으로 바꾸고 무결성·문법·잘못된 호출은 재시도하지 않는다")
  void permanentFailuresAreNotStorageOutages() {
    for (RuntimeException original :
        new RuntimeException[] {
          new org.springframework.dao.DataIntegrityViolationException("constraint failure"),
          new org.springframework.jdbc.BadSqlGrammarException(
              "query", "sql", new java.sql.SQLException()),
          new org.springframework.dao.InvalidDataAccessApiUsageException("bad call")
        }) {
      doThrow(original).when(repository).findById(1L);
      assertThatThrownBy(() -> adapter.findById(1L)).isSameAs(original);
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
          .isInstanceOf(MediaPersistenceUnavailableException.class)
          .hasCause(original);
    }
  }

  @Test
  @DisplayName("#33-S16 커밋 예외 안의 연결·잠금·직렬화 실패만 재시도 대상으로 분류한다")
  void commitFailureClassification() {
    for (String state :
        new String[] {"08006", "40001", "40P01", "55P03", "57014", "23514", "42601"}) {
      var sql = new java.sql.SQLException("database failure", state);
      var failure =
          new org.springframework.transaction.TransactionSystemException(
              "commit failed", new jakarta.persistence.RollbackException(sql));
      assertThat(adapter.isTransientFailure(failure))
          .isEqualTo(!state.equals("23514") && !state.equals("42601"));
    }
  }

  @Test
  @DisplayName("#33-S16 프로그래밍 오류를 DB 장애나 사용자 오류로 바꾸지 않는다")
  void programmingFailure() {
    var original = new IllegalArgumentException("unexpected bug");
    doThrow(original).when(repository).findById(1L);
    assertThatThrownBy(() -> adapter.findById(1L)).isSameAs(original);
  }
}
