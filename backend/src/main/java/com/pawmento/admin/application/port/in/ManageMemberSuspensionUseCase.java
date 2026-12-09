package com.pawmento.admin.application.port.in;

// 관리자 회원 기간 정지 (#1017-R1·R2·R4·R7). 네 기능 모두 요청마다 현재 DB 역할로 관리자인지 확인하고,
// 회원 기본 조회(#665-R1)에서 찾을 수 없는 회원은 없는 회원으로 거절한다
public interface ManageMemberSuspensionUseCase {

  SuspendMemberResult suspend(SuspendMemberCommand command);

  MemberSuspensionView lift(LiftMemberSuspensionCommand command);

  MemberSuspensionHistoryResult history(MemberSuspensionHistoryQuery query);

  SuspensionNoticeResult resendNotice(ResendSuspensionNoticeCommand command);
}
