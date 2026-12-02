package com.pawmento.member.adapter.out.oauth;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("pawmento.oauth.kakao")
public record KakaoOAuthProperties(
		@DefaultValue("") String clientId,
		@DefaultValue("") String clientSecret,
		@DefaultValue("https://kauth.kakao.com/oauth/token") String tokenUri,
		@DefaultValue("https://kapi.kakao.com/v2/user/me") String userInfoUri,
		@DefaultValue("2s") Duration connectTimeout,
		@DefaultValue("3s") Duration readTimeout,
		// 하드 삭제 때 연결 끊기에 쓰는 어드민 키. 비어 있으면 카카오 연결 끊기를 건너뛴다 (#155-S14)
		@DefaultValue("") String adminKey,
		@DefaultValue("https://kapi.kakao.com/v1/user/unlink") String unlinkUri) {

	boolean hasCredentials() {
		return !clientId.isBlank();
	}

	boolean hasClientSecret() {
		return !clientSecret.isBlank();
	}

	boolean hasAdminKey() {
		return !adminKey.isBlank();
	}

}
