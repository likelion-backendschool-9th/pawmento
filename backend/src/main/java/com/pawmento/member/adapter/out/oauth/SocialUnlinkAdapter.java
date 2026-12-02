package com.pawmento.member.adapter.out.oauth;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.UnlinkSocialAccountPort;
import com.pawmento.member.domain.AuthProvider;

// 제공자에 맞는 클라이언트로 연결 끊기를 보낸다. 끊기 클라이언트가 없는 제공자는 건너뛴다 (#155-S14)
@Component
class SocialUnlinkAdapter implements UnlinkSocialAccountPort {

	private static final Logger log = LoggerFactory.getLogger(SocialUnlinkAdapter.class);

	private final Map<AuthProvider, SocialUnlinkClient> clients = new EnumMap<>(AuthProvider.class);

	// Spring이 SocialUnlinkClient 구현 빈(카카오, 구글)을 모두 찾아 리스트로 넣어 준다
	SocialUnlinkAdapter(List<SocialUnlinkClient> clientList) {
		for (SocialUnlinkClient client : clientList) {
			clients.put(client.provider(), client);
		}
	}

	@Override
	public UnlinkResult unlink(AuthProvider provider, String providerUserId, String refreshToken) {
		SocialUnlinkClient client = clients.get(provider);
		if (client == null) {
			log.warn("연결 끊기를 지원하지 않는 제공자라 건너뜁니다: {}", provider);
			return UnlinkResult.SKIPPED;
		}
		return client.unlink(providerUserId, refreshToken);
	}
}
