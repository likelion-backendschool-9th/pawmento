package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.AuthProvider;

// 연결 끊기를 기다리는 소셜 계정 하나. 하드 삭제 때 옮겨 적은 social_unlink_retry 행이다 (#155-S14, #155-S16)
public record PendingUnlink(
		Long id,
		AuthProvider provider,
		String providerUserId,
		String encryptedToken,
		int attempts) {
}
