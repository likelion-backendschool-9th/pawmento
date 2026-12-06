package com.pawmento.question.application.port.out;

import java.time.Instant;
import java.util.List;

public interface LoadQuestionAnswerAuthorsPort {
  /** 저장 시각(answeredAt)이 [from, toExclusive)인 답변의 작성자 id를 중복 없이 오름차순으로 읽는다. 수정 시각은 보지 않는다. */
  List<Long> authorsAnsweredBetween(Instant from, Instant toExclusive);
}
