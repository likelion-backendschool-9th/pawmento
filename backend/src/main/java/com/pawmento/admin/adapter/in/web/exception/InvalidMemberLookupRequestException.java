package com.pawmento.admin.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidMemberLookupRequestException extends RuleViolationException {
  public InvalidMemberLookupRequestException() {
    super("회원 ID 또는 닉네임과 네 자리 태그 중 한 가지로 조회해 주세요.");
  }
}
