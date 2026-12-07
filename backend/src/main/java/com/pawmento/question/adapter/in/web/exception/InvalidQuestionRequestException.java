package com.pawmento.question.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidQuestionRequestException extends RuleViolationException {
  // 요청 record의 Bean Validation 문구도 같은 문구를 쓴다 (#675)
  public static final String MESSAGE = "petId·조회 조건·답변 본문·버전을 확인해 주세요.";

  public InvalidQuestionRequestException() {
    super(MESSAGE);
  }
}
