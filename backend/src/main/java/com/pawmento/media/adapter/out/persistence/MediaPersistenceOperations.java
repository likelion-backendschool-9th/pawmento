package com.pawmento.media.adapter.out.persistence;

import com.pawmento.media.application.exception.*;
import jakarta.persistence.*;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.util.function.Supplier;
import org.hibernate.exception.JDBCConnectionException;
import org.springframework.dao.*;

final class MediaPersistenceOperations {
  private MediaPersistenceOperations() {}

  static <T> T execute(Supplier<T> action) {
    try {
      return action.get();
    } catch (OptimisticLockException | OptimisticLockingFailureException e) {
      throw new MediaConcurrentModificationException(e);
    } catch (RuntimeException e) {
      if (isTransientFailure(e)) throw new MediaPersistenceUnavailableException(e);
      // 무결성·문법·호출 오류는 원인을 보존해 500/영구 실패로 남긴다.
      throw e;
    }
  }

  private static boolean isTransientFailure(Throwable failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof TransientDataAccessException
          || cause instanceof RecoverableDataAccessException
          || cause instanceof DataAccessResourceFailureException
          || cause instanceof JDBCConnectionException
          || cause instanceof jakarta.persistence.QueryTimeoutException
          || cause instanceof LockTimeoutException
          || cause instanceof org.hibernate.exception.LockTimeoutException
          || cause instanceof SQLTransientException
          || cause instanceof SQLRecoverableException) return true;
      if (cause.getCause() == cause) break;
    }
    return false;
  }

  static void execute(Runnable action) {
    execute(
        () -> {
          action.run();
          return null;
        });
  }
}
