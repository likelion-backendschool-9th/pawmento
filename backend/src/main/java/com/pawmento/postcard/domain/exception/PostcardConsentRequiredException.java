package com.pawmento.postcard.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

public class PostcardConsentRequiredException extends RuleViolationException {
  public PostcardConsentRequiredException() {
    super("개인정보 제3자 제공과 국외 이전에 동의하고 만 18세 이상인지 확인해 주세요.");
  }
}
