package com.pawmento.map.application.port.out;
import java.time.Instant;
public interface DeleteExpiredLocationSearchBudgetsPort {
  int deleteExpired(Instant now);
}
