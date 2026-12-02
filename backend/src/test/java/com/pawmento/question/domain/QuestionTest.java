package com.pawmento.question.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class QuestionTest {
  @Test
  @DisplayName("#31-S27 새 시각은 마이크로초 단위를 사용하고 이미 저장된 시각은 복원할 때 유지한다")
  void questionWritesShareTimePrecision() {
    var raw = Instant.parse("2026-11-23T14:59:59.999999999Z");
    var time = Instant.parse("2026-11-23T14:59:59.999999Z");
    var created = Question.create(QuestionMode.ACTIVE, "원본", raw);
    assertThat(created.getCreatedAt()).isEqualTo(time);
    assertThat(created.getUpdatedAt()).isEqualTo(time);
    var stored = Question.restore(1L, created.getMode(), created.getContent(), true,
        created.getCreatedAt(), created.getUpdatedAt(), 0);
    var assigned = QuestionPrompt.assign(2L, QuestionMode.ACTIVE, stored, 1, raw);
    assertThat(assigned.getAssignedAt()).isEqualTo(time);
    var prompt = QuestionPrompt.restore(3L, 2L, QuestionMode.ACTIVE, 1L, "원본", 1, assigned.getAssignedAt());
    var answer = QuestionAnswer.create(prompt, 4L, "보호자", "답변", raw);
    assertThat(answer.getAnsweredAt()).isEqualTo(time);
    assertThat(answer.getUpdatedAt()).isEqualTo(time);
    assertThat(answer.getAnsweredDate()).isEqualTo(java.time.LocalDate.of(2026, 11, 23));
    prompt.complete(raw);
    assertThat(prompt.getCompletedAt()).isEqualTo(time);
    var later = raw.plusSeconds(1);
    assertThat(stored.edit("변경", null, later).getUpdatedAt()).isEqualTo(time.plusSeconds(1));
    answer.edit("수정", later);
    assertThat(answer.getUpdatedAt()).isEqualTo(time.plusSeconds(1));
    assertThat(answer.getAnsweredAt()).isEqualTo(time);
    var storedTime = Instant.parse("2026-11-20T00:00:00.123456789Z");
    var original = Question.restore(1L, QuestionMode.GARDEN, "기억", true, storedTime, storedTime, 1);
    var restoredPrompt = QuestionPrompt.restore(2L, 3L, QuestionMode.GARDEN, 1L, "기억", 1, storedTime, storedTime);
    var restoredAnswer = QuestionAnswer.restore(4L, restoredPrompt, 5L, "보호자", "답변", storedTime,
        storedTime.atZone(java.time.ZoneId.of("Asia/Seoul")).toLocalDate(), storedTime, 1);
    assertThat(original.getCreatedAt()).isEqualTo(storedTime);
    assertThat(original.getUpdatedAt()).isEqualTo(storedTime);
    assertThat(restoredPrompt.getAssignedAt()).isEqualTo(storedTime);
    assertThat(restoredPrompt.getCompletedAt()).isEqualTo(storedTime);
    assertThat(restoredAnswer.getAnsweredAt()).isEqualTo(storedTime);
    assertThat(restoredAnswer.getUpdatedAt()).isEqualTo(storedTime);
  }
}
