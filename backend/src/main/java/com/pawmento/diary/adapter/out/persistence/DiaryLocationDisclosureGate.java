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
    try (var connection = pool.getConnection()) {
      boolean acquired = false;
      Throwable failure = null;
      try {
        while (!(acquired = lock(connection, pet, true))) {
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
        if (acquired)
          try {
            if (!lock(connection, pet, false)) throw new SQLException("Location gate lost");
          } catch (SQLException e) {
            if (failure != null) failure.addSuppressed(e);
            else throw new DiaryLocationGateUnavailableException(e);
          }
      }
    } catch (SQLException e) {
      throw new DiaryLocationGateUnavailableException(e);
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
