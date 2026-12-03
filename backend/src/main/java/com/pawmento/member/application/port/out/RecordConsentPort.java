package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.Set;

import com.pawmento.member.domain.ConsentItem;

// 회원이 동의한 항목을 이력으로 쌓는다. 항목 버전은 지금 정책의 버전이다 (#506-S2·S9)
public interface RecordConsentPort {

	void record(Long memberId, Set<ConsentItem> agreed, Instant agreedAt);

}
