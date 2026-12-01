package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.AuthProvider;

// 제공자가 확인해 준 사용자 정보. refreshToken은 구글이 처음 동의할 때만 준다. 없으면 null (#155-S28)
public record SocialProfile(
    AuthProvider provider,
    String providerUserId,
    String email,
    String nickname,
    String refreshToken) {

    // refresh 토큰이 없는 경우(카카오, 이미 동의한 구글 회원, 테스트)
    public SocialProfile(AuthProvider provider, String providerUserId, String email, String nickname) {
        this(provider, providerUserId, email, nickname, null);
    }
}
