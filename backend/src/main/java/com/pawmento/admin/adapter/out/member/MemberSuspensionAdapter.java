package com.pawmento.admin.adapter.out.member;

import com.pawmento.admin.application.exception.LookupMemberNotFoundException;
import com.pawmento.admin.application.exception.SuspensionNoticeInDoubtException;
import com.pawmento.admin.application.port.in.MemberSuspensionHistoryResult;
import com.pawmento.admin.application.port.in.MemberSuspensionView;
import com.pawmento.admin.application.port.in.SuspendMemberResult;
import com.pawmento.admin.application.port.in.SuspensionNoticeResult;
import com.pawmento.admin.application.port.out.MemberSuspensionPort;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.LiftMemberSuspensionCommand;
import com.pawmento.member.application.port.in.LiftMemberSuspensionUseCase;
import com.pawmento.member.application.port.in.ListMemberSuspensionsUseCase;
import com.pawmento.member.application.port.in.MemberSuspensionResult;
import com.pawmento.member.application.port.in.ResendSuspensionNoticeCommand;
import com.pawmento.member.application.port.in.ResendSuspensionNoticeUseCase;
import com.pawmento.member.application.port.in.SuspendMemberCommand;
import com.pawmento.member.application.port.in.SuspendMemberUseCase;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// member 입력 포트를 부르고 값을 옮긴다. 정지·해제·메일의 충돌(409)은 member 예외 그대로 전역 처리기가 바꾼다.
// 관리자 쪽 확인과 member 처리 사이에 회원이 사라지면 기본 조회와 같은 404로 바꾼다 (#1017)
@Component
@RequiredArgsConstructor
class MemberSuspensionAdapter implements MemberSuspensionPort {
  private final SuspendMemberUseCase suspend;
  private final LiftMemberSuspensionUseCase lift;
  private final ListMemberSuspensionsUseCase list;
  private final ResendSuspensionNoticeUseCase resend;

  public SuspendMemberResult suspend(Long memberId, int days, String reason, Long adminId) {
    var result = found(() -> suspend.suspend(new SuspendMemberCommand(memberId, days, reason, adminId)));
    return new SuspendMemberResult(view(result.suspension()), result.mailSent());
  }

  public MemberSuspensionView lift(Long memberId, Long suspensionId, String reason, Long adminId) {
    return view(found(() -> lift.lift(new LiftMemberSuspensionCommand(memberId, suspensionId, reason, adminId))));
  }

  public MemberSuspensionHistoryResult history(Long memberId) {
    var history = found(() -> list.list(memberId));
    return new MemberSuspensionHistoryResult(history.active() == null ? null : view(history.active()),
        history.items().stream().map(MemberSuspensionAdapter::view).toList());
  }

  public SuspensionNoticeResult resendNotice(Long memberId, Long suspensionId, boolean resendInDoubt) {
    try {
      var result = found(() -> resend.resend(new ResendSuspensionNoticeCommand(memberId, suspensionId, resendInDoubt)));
      return new SuspensionNoticeResult(result.mailSent(), result.noticeSentAt());
    } catch (com.pawmento.member.application.exception.SuspensionNoticeInDoubtException inDoubt) {
      throw new SuspensionNoticeInDoubtException(inDoubt.getMessage());
    }
  }

  private static <T> T found(Supplier<T> call) {
    try {
      return call.get();
    } catch (MemberNotFoundException missing) {
      throw new LookupMemberNotFoundException();
    }
  }

  private static MemberSuspensionView view(MemberSuspensionResult s) {
    return new MemberSuspensionView(s.suspensionId(), s.startsAt(), s.endsAt(), s.reason(), s.suspendedBy(),
        s.liftedAt(), s.liftedBy(), s.liftReason(), s.noticeAttemptedAt(), s.noticeSentAt(), s.noticeFailedAt());
  }
}
