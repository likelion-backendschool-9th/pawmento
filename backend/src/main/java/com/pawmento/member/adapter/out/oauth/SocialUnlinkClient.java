package com.pawmento.member.adapter.out.oauth;

import com.pawmento.member.application.port.out.UnlinkSocialAccountPort.UnlinkResult;
import com.pawmento.member.domain.AuthProvider;

// 제공자 하나(카카오, 구글)의 연결 끊기. SocialUnlinkAdapter가 provider()로 골라 부른다 (#155-S14)
interface SocialUnlinkClient {

	AuthProvider provider();

	UnlinkResult unlink(String providerUserId, String refreshToken);
}
