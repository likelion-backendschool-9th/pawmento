package com.pawmento.member.application.port.in;

import java.time.Instant;

import com.pawmento.member.domain.LocationRevocationStatus;

// ACCEPTED: 철회를 받아들였다. processedBy·processedAt은 그 요청 ID를 처음 처리한 관리자와 시각이고,
// revocationId·revocationStatus는 저장 위치 삭제까지 요청해 전체 철회 작업에 연결했을 때만 있다.
// STALE: 접수 뒤 회원이 다시 동의해 세대가 달라 아무것도 바꾸지 않았다.
// MEMBER_NOT_FOUND: 처음 판정할 때 탈퇴 대기 중이라 아무것도 바꾸지 않았다. processedBy·processedAt은 그 판정의 최초 값이고,
// 회원이 그 뒤 복구해도 같은 요청 ID는 이 결과를 돌려준다. 회원 행이 없으면(하드 삭제) MemberNotFoundException이다 (#956-R6)
public record InquiryLocationRevocationResult(Outcome outcome, Long revocationId,
		LocationRevocationStatus revocationStatus, Long processedBy, Instant processedAt) {

	public enum Outcome {
		ACCEPTED,
		STALE,
		MEMBER_NOT_FOUND
	}

	public static InquiryLocationRevocationResult stale() {
		return new InquiryLocationRevocationResult(Outcome.STALE, null, null, null, null);
	}
}
