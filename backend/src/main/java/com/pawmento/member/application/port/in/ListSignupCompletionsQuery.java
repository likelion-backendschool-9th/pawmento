package com.pawmento.member.application.port.in;

import java.time.Instant;

// 가입 완료 시각을 찾을 반열린 범위 [from, toExclusive). 한국 시간 날짜를 경계로 바꾸는 것은 관리자 쪽이 한다 (#815)
public record ListSignupCompletionsQuery(Instant from, Instant toExclusive) {

	public ListSignupCompletionsQuery {
		if (from == null || toExclusive == null || !from.isBefore(toExclusive)) {
			throw new IllegalArgumentException("가입 완료 조회 범위가 올바르지 않습니다.");
		}
	}
}
