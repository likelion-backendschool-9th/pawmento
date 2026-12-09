package com.pawmento.map.adapter.out.geocoding;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.pawmento.map.application.port.out.LoadStaticMapPort;
import com.pawmento.map.domain.ShareMapFrame;

/**
 * 네이버 정적 지도(Static Map)로 공유 카드의 지도 바탕을 받는다 (#979-R5).
 * 정보 지도 주소 조회와 같은 키를 서버에서만 쓰고, 화면에는 이미지만 넘긴다.
 * 키가 없거나 호출이 실패하면 빈 값을 돌려준다(콘솔에서 Static Map을 켜지 않아 401·403이 와도 같다)
 */
@Component
class NaverStaticMapAdapter implements LoadStaticMapPort {

	private static final Logger log = LoggerFactory.getLogger(NaverStaticMapAdapter.class);

	private static final String PATH = "/map-static/v2/raster";

	private final NaverMapProperties properties;
	private final RestClient restClient;

	@Autowired
	NaverStaticMapAdapter(NaverMapProperties properties) {
		this(properties, builderWithTimeouts(properties));
	}

	NaverStaticMapAdapter(NaverMapProperties properties, RestClient.Builder builder) {
		this.properties = properties;
		this.restClient = builder.baseUrl(properties.baseUrl()).build();
	}

	private static RestClient.Builder builderWithTimeouts(NaverMapProperties properties) {
		HttpClient httpClient = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(properties.readTimeout());
		return RestClient.builder().requestFactory(requestFactory);
	}

	@Override
	public Optional<byte[]> load(ShareMapFrame frame) {
		if (!properties.hasCredentials()) {
			log.warn("네이버 지도 키가 설정되지 않아 공유 카드 지도를 받지 않습니다.");
			return Optional.empty();
		}
		try {
			// 네이버는 중심을 경도,위도 순서로 받는다
			String center = plain(frame.longitude()) + "," + plain(frame.latitude());
			byte[] image = restClient.get()
				.uri(uriBuilder -> uriBuilder.path(PATH)
					.queryParam("w", ShareMapFrame.WIDTH)
					.queryParam("h", frame.height())
					.queryParam("center", center)
					// 네이버 level은 256px 타일 확대 단계보다 한 단계 크게 그린다. 화면이 경로를 그리는 단계(X-Map-Level)와
					// 같은 범위를 받도록 하나 낮춰 보낸다 (#1110)
					.queryParam("level", frame.level() - 1)
					.queryParam("scale", ShareMapFrame.SCALE)
					.queryParam("format", "png")
					.queryParam("lang", "ko")
					.build())
				.header("X-NCP-APIGW-API-KEY-ID", properties.clientId())
				.header("X-NCP-APIGW-API-KEY", properties.clientSecret())
				.retrieve()
				.body(byte[].class);
			return Optional.ofNullable(image).filter(bytes -> bytes.length > 0);
		}
		catch (RestClientException e) {
			// 요청 헤더(키)는 로그에 남기지 않는다
			log.warn("공유 카드 지도를 받지 못했습니다: {}", e.getClass().getSimpleName());
			return Optional.empty();
		}
	}

	private static String plain(double value) {
		return BigDecimal.valueOf(value).toPlainString();
	}

}
