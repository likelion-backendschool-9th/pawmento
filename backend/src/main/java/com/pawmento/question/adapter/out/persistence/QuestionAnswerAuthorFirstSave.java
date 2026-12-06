package com.pawmento.question.adapter.out.persistence;

import java.time.Instant;

// 작성자별 가장 이른 답변 저장 시각을 읽는 조회 결과 (#802-S2)
interface QuestionAnswerAuthorFirstSave {
  Long getMemberId();

  Instant getFirstSavedAt();
}
