package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.List;

public interface LoadSignupCompletionsPort {

	// 가입을 마친(COMPLETED) 회원의 완료 시각 중 [from, toExclusive) 범위를 오름차순으로 (#815)
	List<Instant> loadCompletedBetween(Instant from, Instant toExclusive);
}
