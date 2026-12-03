package com.pawmento.global.exception;

import java.time.Duration;

public abstract class RequestLimitExceededException extends RuntimeException {
  private final Duration retryAfter;

  protected RequestLimitExceededException(Duration retryAfter) {
    if (retryAfter == null
        || retryAfter.isZero()
        || retryAfter.isNegative()
        || (retryAfter.getSeconds() == Long.MAX_VALUE && retryAfter.getNano() > 0)) {
      throw new IllegalArgumentException("retryAfter must round to a positive long number of seconds");
    }
    this.retryAfter = retryAfter;
  }

  public final Duration getRetryAfter() {
    return retryAfter;
  }
}
