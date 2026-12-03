package com.pawmento.map.application.exception;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidLocationSearchRequestException extends RuleViolationException {
  public InvalidLocationSearchRequestException() {
    super("반려동물과 검색 종류를 확인하고 검색어는 올바른 문자로 1~100자 입력해 주세요.");
  }
}
