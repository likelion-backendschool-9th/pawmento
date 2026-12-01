package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.Optional;

public interface LoadRestoreTokenPort {
	// 해시가 같고 만료 전인 토큰을 잠금 없이 읽는다. 회원을 먼저 잠근 뒤 spend로 쓴다
	Optional<RestoreTicket> loadUsable(String tokenHash, Instant now);
}
