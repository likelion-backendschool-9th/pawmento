package com.pawmento.diary.application.port.in;

import java.time.Instant;
import java.util.Objects;

// 관리자 첫 기록 집계가 넘기는 저장 시각 구간이다. from은 포함하고 toExclusive는 뺀다 (#802-S1)
public record ListDiaryAuthorsQuery(Instant from, Instant toExclusive) {
  public ListDiaryAuthorsQuery {
    Objects.requireNonNull(from);
    Objects.requireNonNull(toExclusive);
  }
}
