package com.pawmento.media.application.exception;

/** DB 원인은 보존하되 작업 로그에는 원문/실패 행의 GPS를 출력하지 않는다. */
public class MediaLocationPersistenceUnavailableException
    extends MediaPersistenceUnavailableException {
  public MediaLocationPersistenceUnavailableException(Throwable cause) {
    super(cause);
  }
}
