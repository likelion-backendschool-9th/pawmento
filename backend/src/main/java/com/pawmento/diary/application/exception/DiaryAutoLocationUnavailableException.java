package com.pawmento.diary.application.exception;

public class DiaryAutoLocationUnavailableException
    extends com.pawmento.global.exception.StateConflictException {
  public DiaryAutoLocationUnavailableException() {
    super("자동 위치에 사용할 동의한 사진이 필요합니다.");
  }
}
