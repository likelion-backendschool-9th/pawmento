package com.pawmento.member.adapter.out.oauth;

import java.net.http.HttpClient;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.pawmento.member.application.port.out.UnlinkSocialAccountPort.UnlinkResult;
import com.pawmento.member.domain.AuthProvider;

// 구글 연결 끊기. 로그인 때 받아 둔 refresh 토큰을 취소하면 앱 연결이 끊긴다 (#155-S14, #155-S28)
@Component
class GoogleUnlinkClient implements SocialUnlinkClient {

	private static final Logger log = LoggerFactory.getLogger(GoogleUnlinkClient.class);

	static final String REVOKE_URI = "https://oauth2.googleapis.com/revoke";

	// 구글 오류: 이미 취소됐거나 만료된 토큰. 이미 끊긴 것이므로 성공으로 본다
	private static final String INVALID_TOKEN = "invalid_token";

	private final RestClient restClient;

	@Autowired
	GoogleUnlinkClient(GoogleOAuthProperties properties) {
		this(builderWithTimeouts(properties));
	}

	GoogleUnlinkClient(RestClient.Builder builder) {
		this.restClient = builder.build();
	}

	private static RestClient.Builder builderWithTimeouts(GoogleOAuthProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());
		return RestClient.builder().requestFactory(requestFactory);
	}

	@Override
	public AuthProvider provider() {
		return AuthProvider.GOOGLE;
	}

	@Override
	public UnlinkResult unlink(String providerUserId, String refreshToken) {
		if (refreshToken == null || refreshToken.isBlank()) {
			log.warn("저장된 구글 refresh 토큰이 없어 구글 연결 끊기를 건너뜁니다.");
			return UnlinkResult.SKIPPED;
		}
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("token", refreshToken);
		try {
			restClient.post()
				.uri(REVOKE_URI)
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.toBodilessEntity();
			return UnlinkResult.UNLINKED;
		}
		catch (HttpClientErrorException e) {
			// 4xx. error가 invalid_token이면 이미 끊겨 있다
			GoogleError error = e.getResponseBodyAs(GoogleError.class);
			if (error != null && INVALID_TOKEN.equals(error.error())) {
				return UnlinkResult.UNLINKED;
			}
			log.warn("구글 연결 끊기에 실패했습니다: status={}", e.getStatusCode().value());
			return UnlinkResult.FAILED;
		}
		catch (RestClientException e) {
			// 5xx, 시간 초과, 연결 실패. 토큰은 로그에 남기지 않는다
			log.warn("구글 연결 끊기에 실패했습니다: {}", e.getClass().getSimpleName());
			return UnlinkResult.FAILED;
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record GoogleError(String error) {
	}
}
