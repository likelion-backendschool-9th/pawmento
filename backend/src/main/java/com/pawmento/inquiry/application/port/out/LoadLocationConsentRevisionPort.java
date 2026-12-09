package com.pawmento.inquiry.application.port.out;

// 위치 철회 문의를 접수할 때 회원의 지금 위치 동의 세대를 읽는다 (#956-R6)
public interface LoadLocationConsentRevisionPort {
	boolean accountWithdrawalEnabled();

	long currentRevision(Long memberId);
}
