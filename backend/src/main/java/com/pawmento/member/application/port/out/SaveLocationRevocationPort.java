package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface SaveLocationRevocationPort {

	// PROCESSING 작업을 만든다 (#774)
	LocationRevocationJob create(Long memberId, UUID idempotencyKey, long expectedRevision, Instant now);
}
