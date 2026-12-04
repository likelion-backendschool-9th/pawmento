package com.pawmento.member.application.port.out;

import java.time.Instant;

// 확인자료를 지운다. 6개월 정리와 위치정보 동의 철회 때 쓴다 (#510-R4)
public interface DeleteLocationUsagePort {

	int deleteUsedBefore(Instant cutoff);

	// 그 회원이 위치의 주인인 기록을 모두 지운다
	void deleteOf(Long memberId);
}
