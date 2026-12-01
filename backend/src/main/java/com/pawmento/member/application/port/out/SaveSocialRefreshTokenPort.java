package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.AuthProvider;

// 로그인할 때 새 refresh 토큰을 받았으면 그 소셜 계정에 덮어쓴다 (#155-S28)
public interface SaveSocialRefreshTokenPort {
	void saveRefreshToken(AuthProvider provider, String providerUserId, String encryptedToken);
}
