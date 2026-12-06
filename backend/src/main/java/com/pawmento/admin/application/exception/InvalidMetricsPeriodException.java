package com.pawmento.admin.application.exception;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidMetricsPeriodException extends RuleViolationException {
  public InvalidMetricsPeriodException() {
    super("조회 기간을 확인해 주세요. 시작일은 종료일보다 늦을 수 없고 최대 366일까지 조회할 수 있어요.");
  }
}
