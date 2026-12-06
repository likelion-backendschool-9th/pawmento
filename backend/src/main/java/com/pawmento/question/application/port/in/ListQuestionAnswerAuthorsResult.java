package com.pawmento.question.application.port.in;

import java.util.List;

// 그 구간에 답변을 저장한 작성자 회원 id다. 일상·정원 모드를 함께 보고, 중복 없이 오름차순이다 (#802-S1)
public record ListQuestionAnswerAuthorsResult(List<Long> memberIds) {
  public ListQuestionAnswerAuthorsResult {
    memberIds = List.copyOf(memberIds);
  }
}
