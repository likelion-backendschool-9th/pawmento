package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.UUID;

public interface SaveLegacyLocationRevocationReceiptPort {

	void insertUnmatched(UUID receiptId, Long memberId, Instant receivedAt);
}
