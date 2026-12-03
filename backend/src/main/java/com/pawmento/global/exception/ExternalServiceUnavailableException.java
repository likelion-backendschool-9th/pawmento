package com.pawmento.global.exception;

public abstract class ExternalServiceUnavailableException extends RuntimeException {
  protected ExternalServiceUnavailableException(String message) {
    super(message);
  }

  protected ExternalServiceUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
