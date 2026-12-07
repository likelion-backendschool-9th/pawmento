package com.pawmento.admin.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

public final class LookupMemberNotFoundException extends ResourceNotFoundException {
  public LookupMemberNotFoundException() {
    super("일치하는 회원을 찾을 수 없어요.");
  }
}
