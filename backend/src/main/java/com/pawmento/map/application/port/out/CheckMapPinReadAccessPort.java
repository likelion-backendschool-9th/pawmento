package com.pawmento.map.application.port.out;

/** 핀 읽기에 한정한 현재 OWNER/FAMILY 접근 검사. 산책 시작 권한과 별개다. */
public interface CheckMapPinReadAccessPort {
  void requireAccess(Long memberId, Long petId);
}
