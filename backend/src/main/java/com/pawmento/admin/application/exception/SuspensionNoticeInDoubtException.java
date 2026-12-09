package com.pawmento.admin.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 지난 안내 메일 시도의 결과가 없다. 화면이 중복 가능성을 알리고 다시 확인받도록 코드를 따로 둔다 (#1017-R7, PR #1040 리뷰)
public final class SuspensionNoticeInDoubtException extends StateConflictException {
  public SuspensionNoticeInDoubtException(String message) {
    super(message);
  }
}
