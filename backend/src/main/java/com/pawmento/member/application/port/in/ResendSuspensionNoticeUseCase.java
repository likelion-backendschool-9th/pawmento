package com.pawmento.member.application.port.in;

// 보내지 못한 정지 안내 메일을 다시 보낸다. 처음 보내기와 같은 발송 절차를 써서 메일은 정지마다 한 통이다 (#1017-R7)
public interface ResendSuspensionNoticeUseCase {

	SuspensionNoticeResult resend(ResendSuspensionNoticeCommand command);
}
