package com.pawmento.admin.application.port.in;

import java.time.LocalDate;
import java.util.List;

// 날짜 오름차순. 집계할 값이 없는 날짜도 0으로 채운다. 날짜와 건수만 담는다 (#751-R3)
public record ActivationMetricsResult(List<Day> days) {
  public ActivationMetricsResult {
    days = List.copyOf(days);
  }

  public record Day(LocalDate date, long signupCount, long firstRecordCount) {}
}
