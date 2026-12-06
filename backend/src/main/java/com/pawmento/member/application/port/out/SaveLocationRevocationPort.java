package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface SaveLocationRevocationPort {

	// PROCESSING 작업을 만든다 (#774). 사진 파기 상한은 수락할 때 한 번 정해 바꾸지 않는다 (#775)
	LocationRevocationJob create(Long memberId, UUID idempotencyKey, long expectedRevision, long mediaUpperAssetId,
			Instant now);

	// PROCESSING인 작업만 COMPLETED로 바꾼다. 이미 끝났거나 회원과 함께 지워졌으면 아무것도 바꾸지 않는다 (#775)
	void complete(Long revocationId, Instant now);
}
