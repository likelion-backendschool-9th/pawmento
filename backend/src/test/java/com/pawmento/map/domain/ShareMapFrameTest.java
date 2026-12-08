package com.pawmento.map.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.map.domain.ShareMapFrame.Coordinate;

// 시나리오는 docs/map/walk-garden-mode.md의 5절(#979-R5)에 있다
class ShareMapFrameTest {

	@Test
	@DisplayName("#979-S12 경로 범위가 여백을 남기고 카드 칸에 들어가는 가장 큰 확대 단계와 범위 가운데를 고른다")
	void fitsRouteInCard() {
		// 성수동 일대 약 1.2km × 0.5km
		ShareMapFrame frame = ShareMapFrame.fit(List.of(new Coordinate(37.5420, 127.0330), new Coordinate(37.5465, 127.0465)));

		double world = 256 * Math.pow(2, frame.level());
		double width = (ShareMapFrame.mercatorX(127.0465) - ShareMapFrame.mercatorX(127.0330)) * world;
		double height = (ShareMapFrame.mercatorY(37.5420) - ShareMapFrame.mercatorY(37.5465)) * world;
		assertThat(width).isLessThanOrEqualTo(ShareMapFrame.WIDTH - 2 * ShareMapFrame.PADDING);
		assertThat(height).isLessThanOrEqualTo(ShareMapFrame.HEIGHT - 2 * ShareMapFrame.PADDING);
		// 한 단계 더 당기면 넘친다
		assertThat(width * 2 > ShareMapFrame.WIDTH - 2 * ShareMapFrame.PADDING
				|| height * 2 > ShareMapFrame.HEIGHT - 2 * ShareMapFrame.PADDING).isTrue();
		assertThat(frame.longitude()).isCloseTo(127.03975, within(1e-6));
		assertThat(frame.latitude()).isCloseTo(37.54425, within(1e-4));
	}

	@Test
	@DisplayName("#1007-S21 큰 칸(424×280)으로 맞추면 이미지 높이가 280이고, 세로로 긴 경로는 이전 칸(424×167)보다 크게 당긴다")
	void largeFrameUsesLargeHeight() {
		// 남북으로 약 700m
		List<Coordinate> route = List.of(new Coordinate(37.5420, 127.0400), new Coordinate(37.5483, 127.0402));
		ShareMapFrame classic = ShareMapFrame.fit(route);
		ShareMapFrame large = ShareMapFrame.fit(route, ShareMapFrame.LARGE_HEIGHT);

		assertThat(classic.height()).isEqualTo(ShareMapFrame.HEIGHT);
		assertThat(large.height()).isEqualTo(ShareMapFrame.LARGE_HEIGHT);
		assertThat(large.level()).isGreaterThan(classic.level());
		double world = 256 * Math.pow(2, large.level());
		double height = (ShareMapFrame.mercatorY(37.5420) - ShareMapFrame.mercatorY(37.5483)) * world;
		assertThat(height).isLessThanOrEqualTo(ShareMapFrame.LARGE_HEIGHT - 2 * ShareMapFrame.PADDING);
	}

	@Test
	@DisplayName("#979-S11 27m처럼 짧은 산책은 최대 확대 단계(18)로 당겨 경로가 칸 가운데에 온다")
	void shortWalkUsesMaxLevel() {
		ShareMapFrame frame = ShareMapFrame.fit(List.of(new Coordinate(37.5445, 127.0374), new Coordinate(37.5447, 127.0376)));

		assertThat(frame.level()).isEqualTo(ShareMapFrame.MAX_LEVEL);
		assertThat(frame.latitude()).isCloseTo(37.5446, within(1e-5));
		assertThat(frame.longitude()).isCloseTo(127.0375, within(1e-6));
	}

}
