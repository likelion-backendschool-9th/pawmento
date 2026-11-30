package com.pawmento.diary.adapter.out.persistence;

import com.pawmento.diary.application.exception.DiaryLocationGateUnavailableException;
import com.pawmento.diary.application.port.out.LocationDisclosureGatePort;
import com.zaxxer.hikari.*;
import jakarta.annotation.PreDestroy;
import java.sql.*;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.stereotype.Component;

@Component
@org.springframework.context.annotation.DependsOn("diarySchema")
public class DiaryLocationDisclosureGate implements LocationDisclosureGatePort {
  private final HikariDataSource pool;
  private final ThreadLocal<Connection> current = new ThreadLocal<>();

  public DiaryLocationDisclosureGate(DataSource source) {
    if (!(source instanceof HikariDataSource main))
      throw new IllegalStateException("HikariDataSource required for location gate");
    var config = new HikariConfig();
    config.setJdbcUrl(main.getJdbcUrl());
    config.setUsername(main.getUsername());
    config.setPassword(main.getPassword());
    var properties = new java.util.Properties();
    properties.putAll(main.getDataSourceProperties());
    properties.setProperty("ApplicationName", "pawmento-diary-disclosure");
    properties.setProperty("connectTimeout", "1");
    properties.setProperty("socketTimeout", "1");
    properties.setProperty("cancelSignalTimeout", "1");
    config.setDataSourceProperties(properties);
    config.setPoolName("diary-disclosure-gate");
    config.setMaximumPoolSize(4);
    config.setMinimumIdle(0);
    config.setConnectionTimeout(1000);
    config.setInitializationFailTimeout(-1);
    pool = new HikariDataSource(config);
  }

  @PreDestroy
  public void close() {
    pool.close();
  }

  public <T> T execute(Long pet, Supplier<T> action) {
    if (current.get() != null) throw new IllegalStateException("Nested location gate");
    if (pet == null || pet <= 0)
      throw new com.pawmento.diary.domain.exception.InvalidDiaryQueryException();
    long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
    var token = java.util.UUID.randomUUID();
    try (var connection = pool.getConnection()) {
      boolean acquired = false;
      Throwable failure = null;
      try {
        while (!(acquired = acquire(connection, pet, token))) {
          if (System.nanoTime() >= deadline) throw new SQLException("Location gate timeout");
          try {
            Thread.sleep(25);
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Location gate interrupted", e);
          }
        }
        current.set(connection);
        requireHealthy();
        T result = action.get();
        requireHealthy();
        return result;
      } catch (RuntimeException | Error e) {
        failure = e;
        throw e;
      } finally {
        current.remove();
        // 응답/예외 처리가 끝나기 전에는 예약을 지우지 않는다. 세션 단절은 예약을 해제하지 않는다.
        // 프로세스 종료로 남은 예약은 실행 주체가 중단됐음을 확인한 뒤에만 운영자가 복구한다.
        SQLException cleanupFailure = null;
        try {
          releaseReservationAfterAction(connection, pet, token);
        } catch (SQLException e) {
          cleanupFailure = e;
        }
        if (acquired) {
          try {
            if (!lock(connection, pet, false)) throw new SQLException("Location gate lost");
          } catch (SQLException e) {
            discardConnection(connection, e);
            if (cleanupFailure == null) cleanupFailure = e;
            else cleanupFailure.addSuppressed(e);
          }
        }
        if (cleanupFailure != null) {
          if (failure != null) failure.addSuppressed(cleanupFailure);
          else throw new DiaryLocationGateUnavailableException(cleanupFailure);
        }
      }
    } catch (SQLException e) {
      throw new DiaryLocationGateUnavailableException(e);
    }
  }

  private void releaseReservationAfterAction(Connection connection, Long pet, java.util.UUID token)
      throws SQLException {
    try {
      releaseReservation(connection, pet, token);
    } catch (SQLException original) {
      // SQL 취소는 세션을 살려 둔다. close로 반환하기 전에 물리 연결을 폐기해 잠금 유출을 막는다.
      discardConnection(connection, original);
      try (var cleanup = pool.getConnection()) {
        releaseReservation(cleanup, pet, token);
      } catch (SQLException retry) {
        retry.addSuppressed(original);
        throw retry;
      }
    }
  }

  private void discardConnection(Connection connection, SQLException failure) {
    pool.evictConnection(connection);
    try {
      connection.close();
    } catch (SQLException close) {
      failure.addSuppressed(close);
    }
  }

  private void releaseReservation(Connection connection, Long pet, java.util.UUID token)
      throws SQLException {
    try (var statement =
        connection.prepareStatement(
            "delete from diary_location_disclosure_gate where pet_id=? and token=?")) {
      statement.setLong(1, pet);
      statement.setObject(2, token);
      statement.setQueryTimeout(1);
      statement.executeUpdate();
    }
  }

  private boolean acquire(Connection connection, Long pet, java.util.UUID token)
      throws SQLException {
    if (!lock(connection, pet, true)) return false;
    boolean reserved = false;
    try (var statement =
        connection.prepareStatement(
            "insert into diary_location_disclosure_gate(pet_id,token) values(?,?) on conflict do"
                + " nothing")) {
      statement.setLong(1, pet);
      statement.setObject(2, token);
      statement.setQueryTimeout(1);
      reserved = statement.executeUpdate() == 1;
      return reserved;
    } finally {
      if (!reserved) lock(connection, pet, false);
    }
  }

  private boolean lock(Connection c, Long pet, boolean acquire) throws SQLException {
    String fn = acquire ? "pg_try_advisory_lock" : "pg_advisory_unlock";
    try (var s =
        c.prepareStatement(
            "select " + fn + "(hashtextextended('diary-disclosure:' || cast(? as text),0))")) {
      s.setQueryTimeout(1);
      s.setLong(1, pet);
      try (var r = s.executeQuery()) {
        r.next();
        return r.getBoolean(1);
      }
    } catch (SQLException failure) {
      // 획득/해제 SQL의 결과가 불명확하면 잠금이 없는 연결이라고 가정하지 않는다.
      discardConnection(c, failure);
      throw failure;
    }
  }

  public void requireHealthy() {
    try {
      var c = current.get();
      if (c == null || !c.isValid(1)) throw new SQLException("Location gate unavailable");
    } catch (SQLException e) {
      throw new DiaryLocationGateUnavailableException(e);
    }
  }
}
