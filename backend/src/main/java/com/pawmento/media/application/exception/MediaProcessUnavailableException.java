package com.pawmento.media.application.exception;

/** 파서 장애의 안전한 실행 정보다. 명령 인자·입력 경로·stderr는 진단 필드에 포함하지 않는다. */
public class MediaProcessUnavailableException extends MediaStorageUnavailableException {
  public enum Reason {
    TIMEOUT,
    ABNORMAL_EXIT,
    EXECUTION_FAILURE,
    INTERRUPTED
  }

  public record Diagnostic(
      String stage,
      Reason reason,
      Integer exitCode,
      int cpuLimitSeconds,
      int timeoutSeconds,
      long elapsedMillis,
      Long cpuMillis) {}

  private final Diagnostic diagnostic;

  public MediaProcessUnavailableException(Throwable cause, Diagnostic diagnostic) {
    super(cause);
    this.diagnostic = diagnostic;
  }

  public Diagnostic diagnostic() {
    return diagnostic;
  }

  public boolean budgetRetryCandidate() {
    return diagnostic.reason() == Reason.TIMEOUT || diagnostic.reason() == Reason.ABNORMAL_EXIT;
  }
}
