package com.pawmento.question.application.port.in;

import java.util.List;

// 정원 나비가 고를 수 있는 그 아이의 모든 모드(ACTIVE·GARDEN) 답변 ID다. id 오름차순이다 (#692-R4)
public record ListQuestionAnswerMemoryIdsResult(List<Long> answerIds) {
  public ListQuestionAnswerMemoryIdsResult {
    answerIds = List.copyOf(answerIds);
  }
}
