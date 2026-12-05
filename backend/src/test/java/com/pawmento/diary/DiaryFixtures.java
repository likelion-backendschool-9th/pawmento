package com.pawmento.diary;

import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;

final class DiaryFixtures {
  static final Instant FIXED_INSTANT = Instant.parse("2026-11-17T15:00:00Z");

  private DiaryFixtures() {}

  static void insertMembers(JdbcTemplate jdbc) {
    for (long id : new long[] {9001, 9002}) {
      jdbc.update(
          "insert into member(id,email,nickname,tag,role,created_at)"
              + " values(?,?,?,?, 'USER', now()) on conflict(id) do nothing",
          id,
          "diary-fixture-" + id + "@test.example",
          "일기 작성자",
          Long.toString(id));
    }
  }
}
