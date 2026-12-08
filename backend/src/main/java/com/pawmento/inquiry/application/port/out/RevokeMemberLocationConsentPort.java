package com.pawmento.inquiry.application.port.out;

import java.time.Instant;
import java.util.UUID;

// member의 문의 철회 유스케이스를 부른다 (#956-R6). 트랜잭션 밖에서 부른다(전체 철회가 회원 위치 게이트를 잡는다)
public interface RevokeMemberLocationConsentPort {

	Result revoke(Long adminId, Long memberId, boolean eraseStoredLocations, UUID requestId, long expectedRevision);

	enum Outcome {
		ACCEPTED, STALE, MEMBER_NOT_FOUND
	}

	// ACCEPTED와 member가 판정한 MEMBER_NOT_FOUND는 processedBy·processedAt이 있다. 전체 철회의 ACCEPTED면 revocationId·revocationStatus가 있다
	record Result(Outcome outcome, Long revocationId, String revocationStatus, Long processedBy, Instant processedAt) {
		public static Result of(Outcome outcome) {
			return new Result(outcome, null, null, null, null);
		}
	}
}
