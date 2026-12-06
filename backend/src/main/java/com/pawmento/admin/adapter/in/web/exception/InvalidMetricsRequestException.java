package com.pawmento.admin.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidMetricsRequestException extends RuleViolationException {
  public InvalidMetricsRequestException() {
    super("조회 기간은 from·to에 yyyy-MM-dd 날짜로 한 번씩 보내 주세요.");
  }
}
