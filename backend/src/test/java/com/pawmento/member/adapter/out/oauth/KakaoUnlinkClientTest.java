package com.pawmento.member.adapter.out.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.pawmento.member.application.port.out.UnlinkSocialAccountPort.UnlinkResult;
import com.pawmento.member.domain.AuthProvider;

// 시나리오는 docs/member/withdrawal.md에 있다. 카카오는 가짜 서버로 대신한다
class KakaoUnlinkClientTest {

	private static final String PREFIX = "pawmento.oauth.kakao";

	private static final String UNLINK_URI = "https://kapi.kakao.com/v1/user/unlink";

	private record Fixture(KakaoUnlinkClient client, MockRestServiceServer server) {
	}

	private static Fixture fixture(String adminKey) {
		Map<String, String> settings = new HashMap<>();
		settings.put(PREFIX + ".client-id", "rest-api-key");
		if (!adminKey.isEmpty()) {
			settings.put(PREFIX + ".admin-key", adminKey);
		}
		KakaoOAuthProperties properties = new Binder(new MapConfigurationPropertySource(settings))
				.bindOrCreate(PREFIX, KakaoOAuthProperties.class);
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		return new Fixture(new KakaoUnlinkClient(properties, builder), server);
	}

	private static String errorJson(int code) {
		return """
			{"msg": "kakao error", "code": %d}
			""".formatted(code);
	}

	@Test
	@DisplayName("#155-S14 어드민 키와 카카오 회원번호로 연결 끊기를 요청하고 끊었다고 알린다")
	void unlinksWithAdminKey() {
		Fixture f = fixture("admin-key");
		f.server().expect(requestTo(UNLINK_URI))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Authorization", "KakaoAK admin-key"))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
			.andExpect(content().formDataContains(Map.of(
					"target_id_type", "user_id",
					"target_id", "3812345678")))
			.andRespond(withSuccess("{\"id\": 3812345678}", MediaType.APPLICATION_JSON));

		UnlinkResult result = f.client().unlink("3812345678", null);

		assertThat(f.client().provider()).isEqualTo(AuthProvider.KAKAO);
		assertThat(result).isEqualTo(UnlinkResult.UNLINKED);
		f.server().verify();
	}

	@Test
	@DisplayName("#155-S14 [외부] 이미 이 앱과 연결이 없는 회원(-101)이면 끊긴 것으로 본다")
	void alreadyUnlinkedCountsAsUnlinked() {
		Fixture f = fixture("admin-key");
		f.server().expect(requestTo(UNLINK_URI))
			.andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON).body(errorJson(-101)));

		UnlinkResult result = f.client().unlink("3812345678", null);

		assertThat(result).isEqualTo(UnlinkResult.UNLINKED);
		f.server().verify();
	}

	@Test
	@DisplayName("#155-S14 [외부] 카카오가 다른 이유로 거절하거나 서버 오류면 실패로 알려 다음 작업에서 다시 시도하게 한다")
	void otherErrorsFail() {
		Fixture f = fixture("admin-key");
		f.server().expect(requestTo(UNLINK_URI))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON).body(errorJson(-401)));
		f.server().expect(requestTo(UNLINK_URI))
			.andRespond(withServerError());

		UnlinkResult rejected = f.client().unlink("3812345678", null);
		UnlinkResult serverError = f.client().unlink("3812345678", null);

		assertThat(rejected).isEqualTo(UnlinkResult.FAILED);
		assertThat(serverError).isEqualTo(UnlinkResult.FAILED);
		f.server().verify();
	}

	@Test
	@DisplayName("#155-S14 [외부] 어드민 키가 없으면 카카오를 부르지 않고 건너뛴다")
	void skipsWithoutAdminKey() {
		Fixture f = fixture("");
		f.server().expect(ExpectedCount.never(), requestTo(UNLINK_URI));

		UnlinkResult result = f.client().unlink("3812345678", null);

		assertThat(result).isEqualTo(UnlinkResult.SKIPPED);
		f.server().verify();
	}
}
