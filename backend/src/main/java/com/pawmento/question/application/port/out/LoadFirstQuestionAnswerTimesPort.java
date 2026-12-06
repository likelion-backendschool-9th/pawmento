package com.pawmento.question.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public interface LoadFirstQuestionAnswerTimesPort {
  /** 작성자마다 남아 있는 답변 중 가장 이른 저장 시각을 읽는다. 답변이 없는 작성자는 결과에 없다. */
  Map<Long, Instant> firstAnsweredAt(List<Long> memberIds);
}
