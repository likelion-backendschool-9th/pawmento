package com.pawmento.map.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

public final class MapPinPetNotFoundException extends ResourceNotFoundException {
  public MapPinPetNotFoundException() {
    super("반려동물을 찾을 수 없습니다.");
  }
}
