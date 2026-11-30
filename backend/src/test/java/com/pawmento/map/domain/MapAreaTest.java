package com.pawmento.map.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.map.domain.exception.InvalidMapAreaException;

class MapAreaTest {

	@Test
	@DisplayName("#19-S5 [경계] 영역을 만들면 네 값이 그대로 담기고, 최솟값과 최댓값이 같은 점 영역도 만들 수 있지만 최솟값이 최댓값보다 크면 만들 수 없다. 십진수로 받은 영역은 반올림 전의 값으로 순서를 검사해, double로는 같아지는 1e-400과 0도 역전이다")
	void orderBoundary() {
		MapArea area = MapArea.of(37.4, 126.9, 37.6, 127.1);

		assertThat(area.getMinLatitude()).isEqualTo(37.4);
		assertThat(area.getMinLongitude()).isEqualTo(126.9);
		assertThat(area.getMaxLatitude()).isEqualTo(37.6);
		assertThat(area.getMaxLongitude()).isEqualTo(127.1);
		assertThat(MapArea.of(37.5, 127.0, 37.5, 127.0).getMinLatitude()).isEqualTo(37.5);
		assertThatThrownBy(() -> MapArea.of(37.6, 126.9, 37.4, 127.1)).isInstanceOf(InvalidMapAreaException.class);
		assertThatThrownBy(() -> MapArea.of(37.4, 127.1, 37.6, 126.9)).isInstanceOf(InvalidMapAreaException.class);

		// 십진수로 받은 영역은 반올림 전의 값으로 순서를 검사한다
		assertThatThrownBy(() -> MapArea.of(new BigDecimal("1e-400"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO))
			.isInstanceOf(InvalidMapAreaException.class);
		assertThatThrownBy(() -> MapArea.of(BigDecimal.ZERO, new BigDecimal("37.0000000000000001"), BigDecimal.ZERO,
				new BigDecimal("37"))).isInstanceOf(InvalidMapAreaException.class);

		MapArea decimalArea = MapArea.of(new BigDecimal("-1e-400"), new BigDecimal("126.5"), BigDecimal.ZERO,
				new BigDecimal("127"));
		assertThat(decimalArea.getMinLatitude()).isZero();
		assertThat(decimalArea.getMinLongitude()).isEqualTo(126.5);
		assertThat(MapArea.of(BigDecimal.ONE, BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN).getMaxLongitude())
			.isEqualTo(10.0);
	}

}
