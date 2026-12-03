package com.pawmento.map.adapter.out.persistence;

import com.pawmento.map.domain.LocationSearchBudgetPolicy.*;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "map_location_search_budget",
    uniqueConstraints = @UniqueConstraint(name = LocationSearchBudgetJpaEntity.UNIQUE_WINDOW,
        columnNames = {"scope", "subject_id", "period", "period_start"}),
    indexes = @Index(name = "idx_location_search_budget_expiry", columnList = "period,period_start"))
class LocationSearchBudgetJpaEntity {
  static final String UNIQUE_WINDOW = "uq_location_search_budget_window";
  @Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;
  @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) Scope scope;
  @Column(name = "subject_id", nullable = false) long subjectId;
  @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) Period period;
  @Column(name = "period_start", nullable = false) Instant periodStart;
  @Column(name = "used_count", nullable = false) long usedCount;

  protected LocationSearchBudgetJpaEntity() {}
  LocationSearchBudgetJpaEntity(Window window) {
    scope = window.scope(); subjectId = window.subjectId(); period = window.period(); periodStart = window.start();
  }
}
