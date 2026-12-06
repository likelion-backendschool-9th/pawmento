package com.pawmento.admin.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

public final class AdminAccessDeniedException extends PermissionDeniedException {
  public AdminAccessDeniedException() {
    super("관리자만 운영 현황을 조회할 수 있어요.");
  }
}
