package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface SaveLocationRevocationPort {

	// PROCESSING 작업을 만든다 (#774). 사진 파기 상한은 수락할 때 한 번 정해 바꾸지 않는다 (#775)
	LocationRevocationJob create(Long memberId, UUID idempotencyKey, long expectedRevision, long mediaUpperAssetId,
			Instant now);
}
