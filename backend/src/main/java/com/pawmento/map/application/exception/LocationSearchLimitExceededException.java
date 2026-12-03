package com.pawmento.map.application.exception;
import com.pawmento.global.exception.RequestLimitExceededException;
import java.time.Duration;
public final class LocationSearchLimitExceededException extends RequestLimitExceededException {
  public LocationSearchLimitExceededException(Duration retryAfter) { super(retryAfter); }
}
