package com.pawmento.report.application.port.out;

public interface CheckReporterSuspensionPort {

	// 신고한 회원이 정지 중이면 member가 던지는 예외가 그대로 올라간다(403 MEMBER_SUSPENDED, #1017-R3). 정지 판단은 member가 한다
	void requireNotSuspended(Long memberId);

}
