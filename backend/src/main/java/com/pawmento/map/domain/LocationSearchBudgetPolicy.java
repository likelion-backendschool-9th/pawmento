package com.pawmento.map.domain;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** 서버 정책 값. 운영 기본값은 두지 않는다. */
public record LocationSearchBudgetPolicy(long memberMinute, long serviceMinute, long serviceDay) {
  public LocationSearchBudgetPolicy {
    if (memberMinute <= 0 || serviceMinute <= 0 || serviceDay <= 0)
      throw new IllegalArgumentException("Search budget limits must be positive");
  }

  public enum Scope { SERVICE, MEMBER }
  public enum Period { MINUTE, DAY }
  public record Window(Scope scope, long subjectId, Period period, Instant start, Instant end, long limit) {
    @Override public String toString() { return "SearchBudgetWindow[redacted]"; }
  }

  public List<Window> windows(long memberId, Instant now) {
    if (memberId <= 0) throw new IllegalArgumentException("Member is required");
    Instant minute = now.truncatedTo(ChronoUnit.MINUTES);
    var day = now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate().atStartOfDay(ZoneId.of("Asia/Seoul"));
    return List.of(
        new Window(Scope.SERVICE, 0, Period.DAY, day.toInstant(), day.plusDays(1).toInstant(), serviceDay),
        new Window(Scope.SERVICE, 0, Period.MINUTE, minute, minute.plusSeconds(60), serviceMinute),
        new Window(Scope.MEMBER, memberId, Period.MINUTE, minute, minute.plusSeconds(60), memberMinute));
  }
  @Override public String toString() { return "LocationSearchBudgetPolicy[redacted]"; }
}
