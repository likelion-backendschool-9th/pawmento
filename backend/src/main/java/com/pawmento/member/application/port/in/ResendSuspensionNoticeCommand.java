package com.pawmento.member.application.port.in;

// resendInDoubt: 지난 시도의 결과를 모를 때(메일이 이미 갔을 수 있음)도 다시 보낸다. 관리자가 중복을 감수하고 고른 때만 true다
public record ResendSuspensionNoticeCommand(Long memberId, Long suspensionId, boolean resendInDoubt) {
}
