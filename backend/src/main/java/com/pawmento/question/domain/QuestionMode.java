package com.pawmento.question.domain;

import com.pawmento.question.domain.exception.InvalidQuestionException;

public enum QuestionMode {
  ACTIVE,
  GARDEN;

  // 관리자 질문 등록처럼 모드를 글자로 받는 곳이 쓴다. 없으면 null이고, 없는 모드는 질문 규칙 위반이다 (#675)
  public static QuestionMode from(String value) {
    if (value == null) return null;
    for (var mode : values()) if (mode.name().equals(value)) return mode;
    throw new InvalidQuestionException();
  }
}
