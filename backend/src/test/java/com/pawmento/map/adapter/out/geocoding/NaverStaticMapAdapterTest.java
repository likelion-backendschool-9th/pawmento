package com.pawmento.map.adapter.out.geocoding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.hamcrest.Matchers.startsWith;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.pawmento.map.domain.ShareMapFrame;

// 시나리오는 docs/map/walk-garden-mode.md의 5절(#979-R5)에 있다. 외부 서비스(네이버)는 가짜 서버로 대신한다
class NaverStaticMapAdapterTest {

	private static final ShareMapFrame FRAME = new ShareMapFrame(37.5445, 127.0374, 17, ShareMapFrame.LARGE_HEIGHT);

	private static NaverMapProperties properties(String id, String secret) {
		return new NaverMapProperties(id, secret, "http://naver.test", Duration.ofSeconds(1), Duration.ofSeconds(2));
	}

	@Test
	@DisplayName("#1007-S21 #979-S12 정적 지도를 키 헤더와 함께 받은 칸 크기(큰 카드 424×280)·중심(경도,위도)·한 단계 낮춘 확대 단계·2배 해상도로 요청하고 PNG를 돌려준다")
	void requestsStaticMap() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		server.expect(requestTo(startsWith("http://naver.test/map-static/v2/raster")))
			.andExpect(queryParam("w", "424"))
			.andExpect(queryParam("h", "280"))
			.andExpect(queryParam("center", "127.0374,37.5445"))
			.andExpect(queryParam("level", "16"))
			.andExpect(queryParam("scale", "2"))
			.andExpect(header("X-NCP-APIGW-API-KEY-ID", "id"))
			.andExpect(header("X-NCP-APIGW-API-KEY", "secret"))
			.andRespond(withSuccess(new byte[] { (byte) 0x89, 'P', 'N', 'G' }, MediaType.IMAGE_PNG));

		assertThat(new NaverStaticMapAdapter(properties("id", "secret"), builder).load(FRAME))
			.hasValueSatisfying(image -> assertThat(image).startsWith((byte) 0x89));
		server.verify();
	}

	@Test
	@DisplayName("#979-S13 Static Map을 켜지 않아 401이 오거나 키가 없으면 빈 값이고, 키가 없으면 외부로 요청하지 않는다")
	void emptyWhenUnavailable() {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		server.expect(requestTo(startsWith("http://naver.test/map-static/v2/raster")))
			.andRespond(withStatus(HttpStatus.UNAUTHORIZED));
		assertThat(new NaverStaticMapAdapter(properties("id", "secret"), builder).load(FRAME)).isEmpty();
		server.verify();

		RestClient.Builder noKeyBuilder = RestClient.builder();
		MockRestServiceServer noKeyServer = MockRestServiceServer.bindTo(noKeyBuilder).build();
		assertThat(new NaverStaticMapAdapter(properties("", ""), noKeyBuilder).load(FRAME)).isEmpty();
		noKeyServer.verify();
	}

}
