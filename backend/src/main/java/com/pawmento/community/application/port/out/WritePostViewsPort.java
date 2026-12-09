package com.pawmento.community.application.port.out;

import java.time.Instant;

public interface WritePostViewsPort {

	// 마지막 집계 시각이 없거나 재집계 기준 이하일 때만 시각을 갱신하고 누적값을 올린다
	void countIfEligible(Long postId, Long memberId, Instant viewedAt, Instant recountCutoff);

}
