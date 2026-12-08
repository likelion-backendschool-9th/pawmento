package com.pawmento.diary.application.exception;

import com.pawmento.global.exception.StateConflictException;

public class DiaryLocationShareConflictException extends StateConflictException {
  public DiaryLocationShareConflictException() {
    super("가족 목록이나 위치가 바뀌었거나 공유 확인이 만료됐어요. 위치와 공유할 가족을 다시 확인해 주세요.");
  }
}
