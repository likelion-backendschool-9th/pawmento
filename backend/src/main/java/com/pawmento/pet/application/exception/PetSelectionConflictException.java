package com.pawmento.pet.application.exception;

import com.pawmento.global.exception.StateConflictException;

public class PetSelectionConflictException extends StateConflictException {
  public PetSelectionConflictException() {
    super("다른 요청에서 기본 아이를 변경했어요. 다시 확인해 주세요.");
  }
}
