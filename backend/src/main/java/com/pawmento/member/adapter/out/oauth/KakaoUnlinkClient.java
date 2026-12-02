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

// 카카오 연결 끊기. 사용자 토큰 없이 어드민 키와 회원번호로 끊는다 (#155-S14)
@Component
class KakaoUnlinkClient implements SocialUnlinkClient {

	private static final Logger log = LoggerFactory.getLogger(KakaoUnlinkClient.class);

	// 카카오 오류 코드: 이 앱과 연결되지 않은 사용자. 이미 끊긴 것이므로 성공으로 본다
	private static final int NOT_REGISTERED_USER = -101;

	private final KakaoOAuthProperties properties;

	private final RestClient restClient;

	@Autowired
	KakaoUnlinkClient(KakaoOAuthProperties properties) {
		this(properties, builderWithTimeouts(properties));
	}

	KakaoUnlinkClient(KakaoOAuthProperties properties, RestClient.Builder builder) {
		this.properties = properties;
		this.restClient = builder.build();
	}

	private static RestClient.Builder builderWithTimeouts(KakaoOAuthProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());
		return RestClient.builder().requestFactory(requestFactory);
	}

	@Override
	public AuthProvider provider() {
		return AuthProvider.KAKAO;
	}

	@Override
	public UnlinkResult unlink(String providerUserId, String refreshToken) {
		if (!properties.hasAdminKey()) {
			log.warn("KAKAO_ADMIN_KEY가 없어 카카오 연결 끊기를 건너뜁니다.");
			return UnlinkResult.SKIPPED;
		}
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("target_id_type", "user_id");
		form.add("target_id", providerUserId);
		try {
			restClient.post()
				.uri(properties.unlinkUri())
				.header("Authorization", "KakaoAK " + properties.adminKey())
				.contentType(MediaType.APPLICATION_FORM_URLENCODED)
				.body(form)
				.retrieve()
				.toBodilessEntity();
			return UnlinkResult.UNLINKED;
		}
		catch (HttpClientErrorException e) {
			// 4xx. 본문의 code가 -101이면 이미 끊겨 있다
			KakaoError error = e.getResponseBodyAs(KakaoError.class);
			if (error != null && error.code() != null && error.code() == NOT_REGISTERED_USER) {
				return UnlinkResult.UNLINKED;
			}
			int status = e.getStatusCode().value();
			// 401·403은 어드민 키 설정 문제라 다시 해도 같다. 사흘 동안 조용히 실패하지 않게 시도마다 error로 남긴다 (#436 리뷰)
			if (status == 401 || status == 403) {
				log.error("카카오 어드민 키를 확인해 주세요. 연결 끊기가 거절됐습니다: status={}", status);
			}
			else {
				log.warn("카카오 연결 끊기에 실패했습니다: status={}", status);
			}
			return UnlinkResult.FAILED;
		}
		catch (RestClientException e) {
			// 5xx, 시간 초과, 연결 실패. 키는 로그에 남기지 않는다
			log.warn("카카오 연결 끊기에 실패했습니다: {}", e.getClass().getSimpleName());
			return UnlinkResult.FAILED;
		}
	}

	@JsonIgnoreProperties(ignoreUnknown = true)
	record KakaoError(Integer code, String msg) {
	}
}
