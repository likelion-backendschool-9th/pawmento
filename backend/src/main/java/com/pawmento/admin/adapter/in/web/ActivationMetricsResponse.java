package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.ActivationMetricsResult;
import java.time.LocalDate;
import java.util.List;

// 날짜와 건수만 응답한다 (#751-R3)
record ActivationMetricsResponse(LocalDate date, long signupCount, long firstRecordCount) {
  static List<ActivationMetricsResponse> from(ActivationMetricsResult result) {
    return result.days().stream()
        .map(day -> new ActivationMetricsResponse(day.date(), day.signupCount(), day.firstRecordCount()))
        .toList();
  }
}
