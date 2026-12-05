package com.pawmento.garden.application.port.out;

import java.util.List;

public interface LoadQuestionAnswerMemoryIdsPort {
  /** 요청 회원의 가족 접근을 확인하고, 그 아이의 모든 모드 답변 ID를 id 오름차순으로 읽는다. */
  List<Long> answerIds(Long memberId, Long petId);
}
