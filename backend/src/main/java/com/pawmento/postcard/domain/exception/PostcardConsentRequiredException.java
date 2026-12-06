package com.pawmento.postcard.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

public class PostcardConsentRequiredException extends RuleViolationException {
  public PostcardConsentRequiredException() {
    super("외부 AI 서비스 전송에 동의하고 만 18세 이상인지 확인해 주세요.");
  }
}
