package com.pawmento.member.application.port.out;

import java.time.Instant;

// 복구 토큰을 저장한다. 원문이 아니라 해시와, 발급할 때의 탈퇴 세대를 함께 남긴다 (#155-R3)
public interface SaveRestoreTokenPort {
	void save(Long memberId, String tokenHash, int authVersion, Instant expiresAt, Instant now);
}