package com.pawmento.diary.application.exception;

public class DiaryLocationGateUnavailableException
    extends com.pawmento.global.exception.StorageUnavailableException {
  public DiaryLocationGateUnavailableException(Throwable cause) {
    super("위치 처리 잠금을 확보하지 못했습니다. 잠시 후 다시 시도해 주세요.", cause);
  }
}
