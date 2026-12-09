package com.pawmento.admin.application.port.out;

import com.pawmento.admin.application.port.in.MemberSuspensionHistoryResult;
import com.pawmento.admin.application.port.in.MemberSuspensionView;
import com.pawmento.admin.application.port.in.SuspendMemberResult;
import com.pawmento.admin.application.port.in.SuspensionNoticeResult;

// 정지 저장·해제·이력·안내 메일은 member가 한다. 정지 스위치, 지금 정지 판정, 메일 발송 절차도 member가 정한다 (#1017)
public interface MemberSuspensionPort {

  SuspendMemberResult suspend(Long memberId, int days, String reason, Long adminId);

  MemberSuspensionView lift(Long memberId, Long suspensionId, String reason, Long adminId);

  MemberSuspensionHistoryResult history(Long memberId);

  SuspensionNoticeResult resendNotice(Long memberId, Long suspensionId, boolean resendInDoubt);
}
