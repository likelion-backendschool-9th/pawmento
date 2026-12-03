package com.pawmento.map.application.port.out;
import com.pawmento.map.domain.LocationSearchBudgetPolicy;
import java.time.Instant;
public interface ReserveLocationSearchBudgetPort {
  /** 반환 전에 독립 트랜잭션으로 예약을 커밋한다. */
  void reserve(long memberId, LocationSearchBudgetPolicy policy, Instant now);
}
