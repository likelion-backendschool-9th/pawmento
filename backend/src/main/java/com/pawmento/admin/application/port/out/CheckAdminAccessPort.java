package com.pawmento.admin.application.port.out;

public interface CheckAdminAccessPort {
  /** 요청마다 현재 DB 역할이 ADMIN인지 확인한다. 아니면 권한 없음으로 거절한다 (#645-R5) */
  void requireAdmin(Long memberId);
}
