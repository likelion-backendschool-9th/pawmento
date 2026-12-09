package com.pawmento.diary.application.exception;

import com.pawmento.global.exception.StateConflictException;

public class DiaryLocationWriteProofException extends StateConflictException {
  public DiaryLocationWriteProofException() {
    super("일기 위치 저장 확인이 필요해요. 최신 작성 화면에서 다시 시도하거나 위치를 빼고 저장해 주세요.");
  }
}
