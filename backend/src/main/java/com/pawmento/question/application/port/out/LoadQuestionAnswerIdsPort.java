package com.pawmento.question.application.port.out;

import java.util.List;

public interface LoadQuestionAnswerIdsPort {
  /** 그 아이의 모든 모드 답변 ID를 id 오름차순으로 읽는다. */
  List<Long> answerIds(Long petId);
}
