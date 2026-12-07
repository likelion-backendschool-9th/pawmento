package com.pawmento.member.application.port.out;

import java.time.Instant;

import com.pawmento.member.domain.AuthProvider;

// 소셜 연결 요청 확인값 한 건 (#109-R4). state와 브라우저 확인값은 해시만 담는다
public record SocialLinkState(Long memberId, AuthProvider provider, String stateHash, String browserHash,
		Instant expiresAt) {
}
