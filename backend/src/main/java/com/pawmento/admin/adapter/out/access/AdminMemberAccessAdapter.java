package com.pawmento.admin.adapter.out.access;

import com.pawmento.admin.application.exception.AdminAccessDeniedException;
import com.pawmento.admin.application.port.out.CheckAdminAccessPort;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 쿠키의 역할이 아니라 member 입력 포트의 현재 역할로 확인한다. 권한을 회수한 뒤의 기존 세션도 거절한다 (#645-R5)
@Component
@RequiredArgsConstructor
class AdminMemberAccessAdapter implements CheckAdminAccessPort {
  private final GetMemberUseCase members;

  public void requireAdmin(Long memberId) {
    if (memberId == null || memberId <= 0) throw new AdminAccessDeniedException();
    try {
      if (!"ADMIN".equals(members.get(new GetMemberQuery(memberId)).role()))
        throw new AdminAccessDeniedException();
    } catch (MemberNotFoundException missing) {
      throw new AdminAccessDeniedException();
    }
  }
}
