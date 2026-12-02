package com.pawmento.member.adapter.out.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.pawmento.member.application.port.out.UnlinkSocialAccountPort.UnlinkResult;
import com.pawmento.member.domain.AuthProvider;

// 시나리오는 docs/member/withdrawal.md에 있다. 구글은 가짜 서버로 대신한다
class GoogleUnlinkClientTest {

	private record Fixture(GoogleUnlinkClient client, MockRestServiceServer server) {
	}

	private static Fixture fixture() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		return new Fixture(new GoogleUnlinkClient(builder), server);
	}

	private static String errorJson(String error) {
		return """
			{"error": "%s", "error_description": "google error"}
			""".formatted(error);
	}

	@Test
	@DisplayName("#155-S14 저장해 둔 refresh 토큰을 취소해 구글 연결을 끊고 끊었다고 알린다")
	void revokesRefreshToken() {
		Fixture f = fixture();
		f.server().expect(requestTo(GoogleUnlinkClient.REVOKE_URI))
			.andExpect(method(HttpMethod.POST))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
			.andExpect(content().formDataContains(Map.of("token", "google-refresh-token")))
			.andRespond(withSuccess());

		UnlinkResult result = f.client().unlink("g-123", "google-refresh-token");

		assertThat(f.client().provider()).isEqualTo(AuthProvider.GOOGLE);
		assertThat(result).isEqualTo(UnlinkResult.UNLINKED);
		f.server().verify();
	}

	@Test
	@DisplayName("#155-S14 [외부] 이미 취소되거나 만료된 토큰(invalid_token)이면 끊긴 것으로 본다")
	void invalidTokenCountsAsUnlinked() {
		Fixture f = fixture();
		f.server().expect(requestTo(GoogleUnlinkClient.REVOKE_URI))
			.andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON).body(errorJson("invalid_token")));

		UnlinkResult result = f.client().unlink("g-123", "google-refresh-token");

		assertThat(result).isEqualTo(UnlinkResult.UNLINKED);
		f.server().verify();
	}

	@Test
	@DisplayName("#155-S14 [외부] 구글이 다른 이유로 거절하거나 서버 오류면 실패로 알려 다음 작업에서 다시 시도하게 한다")
	void otherErrorsFail() {
		Fixture f = fixture();
		f.server().expect(requestTo(GoogleUnlinkClient.REVOKE_URI))
			.andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON).body(errorJson("invalid_request")));
		f.server().expect(requestTo(GoogleUnlinkClient.REVOKE_URI))
			.andRespond(withServerError());

		UnlinkResult rejected = f.client().unlink("g-123", "google-refresh-token");
		UnlinkResult serverError = f.client().unlink("g-123", "google-refresh-token");

		assertThat(rejected).isEqualTo(UnlinkResult.FAILED);
		assertThat(serverError).isEqualTo(UnlinkResult.FAILED);
		f.server().verify();
	}

	@Test
	@DisplayName("#155-S14 [외부] 저장된 refresh 토큰이 없으면 구글을 부르지 않고 건너뛴다")
	void skipsWithoutToken() {
		Fixture f = fixture();
		f.server().expect(ExpectedCount.never(), requestTo(GoogleUnlinkClient.REVOKE_URI));

		UnlinkResult withoutToken = f.client().unlink("g-123", null);
		UnlinkResult blankToken = f.client().unlink("g-123", " ");

		assertThat(withoutToken).isEqualTo(UnlinkResult.SKIPPED);
		assertThat(blankToken).isEqualTo(UnlinkResult.SKIPPED);
		f.server().verify();
	}
}
