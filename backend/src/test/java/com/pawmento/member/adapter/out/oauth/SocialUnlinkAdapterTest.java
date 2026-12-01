package com.pawmento.member.adapter.out.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.application.port.out.UnlinkSocialAccountPort.UnlinkResult;
import com.pawmento.member.domain.AuthProvider;

// 시나리오는 docs/member/withdrawal.md에 있다. 제공자 클라이언트는 받은 값을 적어 두는 가짜로 대신한다
class SocialUnlinkAdapterTest {

	private static final class RecordingClient implements SocialUnlinkClient {

		private final AuthProvider provider;

		private final UnlinkResult result;

		private final List<String> calls = new ArrayList<>();

		RecordingClient(AuthProvider provider, UnlinkResult result) {
			this.provider = provider;
			this.result = result;
		}

		@Override
		public AuthProvider provider() {
			return provider;
		}

		@Override
		public UnlinkResult unlink(String providerUserId, String refreshToken) {
			calls.add(providerUserId + ":" + refreshToken);
			return result;
		}
	}

	@Test
	@DisplayName("#155-S14 제공자에 맞는 클라이언트로만 연결 끊기를 보내고 그 결과를 그대로 돌려준다")
	void routesToProviderClient() {
		RecordingClient kakao = new RecordingClient(AuthProvider.KAKAO, UnlinkResult.UNLINKED);
		RecordingClient google = new RecordingClient(AuthProvider.GOOGLE, UnlinkResult.FAILED);
		SocialUnlinkAdapter adapter = new SocialUnlinkAdapter(List.of(kakao, google));

		UnlinkResult kakaoResult = adapter.unlink(AuthProvider.KAKAO, "3812345678", null);
		UnlinkResult googleResult = adapter.unlink(AuthProvider.GOOGLE, "g-123", "google-refresh-token");

		assertThat(kakaoResult).isEqualTo(UnlinkResult.UNLINKED);
		assertThat(googleResult).isEqualTo(UnlinkResult.FAILED);
		assertThat(kakao.calls).containsExactly("3812345678:null");
		assertThat(google.calls).containsExactly("g-123:google-refresh-token");
	}

	@Test
	@DisplayName("#155-S14 [외부] 끊기 클라이언트가 없는 제공자는 아무도 부르지 않고 건너뛴다")
	void skipsUnsupportedProvider() {
		RecordingClient kakao = new RecordingClient(AuthProvider.KAKAO, UnlinkResult.UNLINKED);
		SocialUnlinkAdapter adapter = new SocialUnlinkAdapter(List.of(kakao));

		UnlinkResult result = adapter.unlink(AuthProvider.NAVER, "n-123", null);

		assertThat(result).isEqualTo(UnlinkResult.SKIPPED);
		assertThat(kakao.calls).isEmpty();
	}
}
