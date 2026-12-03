package com.pawmento.map.application.exception;
import com.pawmento.global.exception.ExternalServiceUnavailableException;
public final class LocationSearchUnavailableException extends ExternalServiceUnavailableException {
  public LocationSearchUnavailableException() { super("Location search is not configured"); }
}
