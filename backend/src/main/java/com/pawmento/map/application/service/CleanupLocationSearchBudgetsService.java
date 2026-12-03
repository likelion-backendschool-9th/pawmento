package com.pawmento.map.application.service;
import com.pawmento.map.application.port.in.CleanupLocationSearchBudgetsUseCase;
import com.pawmento.map.application.port.out.DeleteExpiredLocationSearchBudgetsPort;
import java.time.Clock;
import java.util.Objects;
/** 직접 실행용. 운영 스케줄/빈 등록은 공급자 연결 단계에서 한다. */
public final class CleanupLocationSearchBudgetsService implements CleanupLocationSearchBudgetsUseCase {
  private final DeleteExpiredLocationSearchBudgetsPort budgets;
  private final Clock clock;
  public CleanupLocationSearchBudgetsService(DeleteExpiredLocationSearchBudgetsPort budgets, Clock clock) {
    this.budgets = Objects.requireNonNull(budgets);
    this.clock = Objects.requireNonNull(clock);
  }
  public int cleanup() { return budgets.deleteExpired(clock.instant()); }
}
