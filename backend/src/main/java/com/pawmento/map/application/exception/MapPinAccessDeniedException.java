package com.pawmento.map.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

public final class MapPinAccessDeniedException extends PermissionDeniedException {
  public MapPinAccessDeniedException() {
    super("이 아이의 위치를 조회할 수 없습니다.");
  }
}
