package com.pawmento.question.application.port.in;

import java.util.Optional;

public interface GetQuestionAnswerMemoryUseCase {
  /** 그 아이의 답변이 아니거나 지워졌으면 비어 있다. */
  Optional<GetQuestionAnswerMemoryResult> get(GetQuestionAnswerMemoryQuery query);
}
