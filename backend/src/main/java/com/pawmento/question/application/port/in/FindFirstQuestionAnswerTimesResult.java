package com.pawmento.question.application.port.in;

import java.time.Instant;
import java.util.List;

// 작성자마다 남아 있는 답변 중 가장 이른 저장 시각(answeredAt)이다. 일상·정원 모드를 함께 보고,
// 답변이 없는 작성자는 빠진다. 회원 id 오름차순이다 (#802-S2·S3)
public record FindFirstQuestionAnswerTimesResult(List<Author> authors) {
  public FindFirstQuestionAnswerTimesResult {
    authors = List.copyOf(authors);
  }

  public record Author(Long memberId, Instant firstSavedAt) {}
}
