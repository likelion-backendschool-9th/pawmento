package com.pawmento.admin.application.service;

import com.pawmento.admin.application.exception.LookupMemberNotFoundException;
import com.pawmento.admin.application.port.in.LiftMemberSuspensionCommand;
import com.pawmento.admin.application.port.in.ManageMemberSuspensionUseCase;
import com.pawmento.admin.application.port.in.MemberSuspensionHistoryQuery;
import com.pawmento.admin.application.port.in.MemberSuspensionHistoryResult;
import com.pawmento.admin.application.port.in.MemberSuspensionView;
import com.pawmento.admin.application.port.in.ResendSuspensionNoticeCommand;
import com.pawmento.admin.application.port.in.SuspendMemberCommand;
import com.pawmento.admin.application.port.in.SuspendMemberResult;
import com.pawmento.admin.application.port.in.SuspensionNoticeResult;
import com.pawmento.admin.application.port.out.CheckAdminAccessPort;
import com.pawmento.admin.application.port.out.LoadMemberForAdminPort;
import com.pawmento.admin.application.port.out.MemberSuspensionPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// 트랜잭션을 열지 않는다. 정지는 member가 커밋한 뒤 안내 메일을 보내야 한다 (#1017-R7)
@Service
@RequiredArgsConstructor
public class ManageMemberSuspensionService implements ManageMemberSuspensionUseCase {
  private final CheckAdminAccessPort access;
  private final LoadMemberForAdminPort members;
  private final MemberSuspensionPort suspensions;

  @Override
  public SuspendMemberResult suspend(SuspendMemberCommand command) {
    requireTarget(command.adminId(), command.memberId());
    return suspensions.suspend(command.memberId(), command.days(), command.reason(), command.adminId());
  }

  @Override
  public MemberSuspensionView lift(LiftMemberSuspensionCommand command) {
    requireTarget(command.adminId(), command.memberId());
    return suspensions.lift(command.memberId(), command.suspensionId(), command.reason(), command.adminId());
  }

  @Override
  public MemberSuspensionHistoryResult history(MemberSuspensionHistoryQuery query) {
    requireTarget(query.adminId(), query.memberId());
    return suspensions.history(query.memberId());
  }

  @Override
  public SuspensionNoticeResult resendNotice(ResendSuspensionNoticeCommand command) {
    requireTarget(command.adminId(), command.memberId());
    return suspensions.resendNotice(command.memberId(), command.suspensionId(), command.resendInDoubt());
  }

  // 권한을 먼저 본다. 일반 회원이 회원이 있는지를 알아낼 수 없게 한다 (#645-R5)
  private void requireTarget(Long adminId, Long memberId) {
    access.requireAdmin(adminId);
    members.byId(memberId).orElseThrow(LookupMemberNotFoundException::new);
  }
}
