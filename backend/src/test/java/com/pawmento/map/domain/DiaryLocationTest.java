package com.pawmento.map.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.map.domain.exception.InvalidCoordinatesException;
import com.pawmento.map.domain.exception.InvalidDiaryLocationException;

// 시나리오는 docs/map/memory-location.md(#19)와 docs/map/photo-location.md(#44)에 있다. 값의 범위와 규칙은 도메인이 마지막으로 지킨다
class DiaryLocationTest {

	// 기능 코드는 위치를 DiaryLocationValue로 쓴다. 좌표 범위와 장소 이름 규칙을 이 값으로 확인한다
	private static DiaryLocationValue location(double latitude, double longitude, String placeName) {
		return new DiaryLocationValue(latitude, longitude, placeName);
	}

	@Test
	@DisplayName("#19-S2 위도는 -90~90, 경도는 -180~180 경계값까지 받고, 범위를 벗어나거나 숫자가 아니면 만들 수 없다")
	void coordinateRange() {
		for (double latitude : new double[] { -90.0, 0.0, 90.0 }) {
			assertThat(location(latitude, 0.0, null).latitude()).isEqualTo(latitude);
		}
		for (double longitude : new double[] { -180.0, 0.0, 180.0 }) {
			assertThat(location(0.0, longitude, null).longitude()).isEqualTo(longitude);
		}
		for (double latitude : new double[] { -90.0001, 90.0001, Double.NaN, Double.POSITIVE_INFINITY,
				Double.NEGATIVE_INFINITY }) {
			assertThatThrownBy(() -> location(latitude, 0.0, null)).as("위도 %s", latitude)
				.isInstanceOf(InvalidCoordinatesException.class)
				.hasMessageContaining("위도");
		}
		for (double longitude : new double[] { -180.0001, 180.0001, Double.NaN, Double.POSITIVE_INFINITY,
				Double.NEGATIVE_INFINITY }) {
			assertThatThrownBy(() -> location(0.0, longitude, null)).as("경도 %s", longitude)
				.isInstanceOf(InvalidCoordinatesException.class)
				.hasMessageContaining("경도");
		}
	}

	@Test
	@DisplayName("#19-S1 [경계] 장소 이름은 앞뒤 공백을 뗀 뒤 255자까지 받고 넘으면 만들 수 없다")
	void limitsPlaceNameLength() {
		assertThat(location(0.0, 0.0, "가".repeat(255)).placeName()).hasSize(255);
		assertThat(location(0.0, 0.0, " " + "가".repeat(255) + " ").placeName()).isEqualTo("가".repeat(255));
		assertThatThrownBy(() -> location(0.0, 0.0, "가".repeat(256))).isInstanceOf(InvalidDiaryLocationException.class)
			.hasMessageContaining("255");
	}

	@Test
	@DisplayName("#44-S6 도메인이 최초 반영·재전송·오래된 revision·계약 위반을 판정한다")
	void decidesIncomingRevision() {
		var value = new DiaryLocationValue(37, 127, "공원");
		var current =
				new DiaryLocationState(
						10L, 1L, 2L, 3L, 37, 127, "공원", LocationSource.MANUAL, null, 7, 0L);
		assertThat(DiaryLocation.assess(null, 2L, 3L, 0, value))
				.isEqualTo(DiaryLocation.ApplyDecision.APPLIED);
		assertThat(DiaryLocation.assess(null, 2L, 3L, 0, null))
				.isEqualTo(DiaryLocation.ApplyDecision.DUPLICATE);
		assertThat(DiaryLocation.assess(current, 2L, 3L, 6, value))
				.isEqualTo(DiaryLocation.ApplyDecision.STALE);
		assertThat(DiaryLocation.assess(current, 2L, 3L, 7, value))
				.isEqualTo(DiaryLocation.ApplyDecision.DUPLICATE);
		assertThat(DiaryLocation.assess(current, 2L, 3L, 8, value))
				.isEqualTo(DiaryLocation.ApplyDecision.APPLIED);
		assertThat(DiaryLocation.assess(current, 2L, 3L, 8, null))
				.isEqualTo(DiaryLocation.ApplyDecision.APPLIED);
		assertThat(DiaryLocation.assess(current, 2L, 3L, 7, null))
				.isEqualTo(DiaryLocation.ApplyDecision.CONTRACT_VIOLATION);
		assertThat(DiaryLocation.assess(current, 2L, 3L, 7, new DiaryLocationValue(38, 127, "공원")))
				.isEqualTo(DiaryLocation.ApplyDecision.CONTRACT_VIOLATION);
		assertThat(DiaryLocation.assess(current, 20L, 3L, 8, value))
				.isEqualTo(DiaryLocation.ApplyDecision.CONTRACT_VIOLATION);
		assertThat(DiaryLocation.assess(current, 2L, 30L, 6, value))
				.isEqualTo(DiaryLocation.ApplyDecision.CONTRACT_VIOLATION);
		var corrupt =
				new DiaryLocationState(
						10L, 1L, 2L, 3L, 37, 127, "공원", LocationSource.MANUAL, 99L, 7, 0L);
		assertThat(DiaryLocation.assess(corrupt, 2L, 3L, 7, value))
				.isEqualTo(DiaryLocation.ApplyDecision.CONTRACT_VIOLATION);
	}

	@Test
	@DisplayName("#44-S6 명시적 정정도 관측 이후 바뀐 행은 STALE이고 같은 관측값만 반영한다")
	void decidesReconciliation() {
		var value = new DiaryLocationValue(37, 127, "공원");
		var observed = new DiaryLocationState(10L, 1L, 2L, 3L, 37, 127, "공원", LocationSource.MANUAL, null, 7, 0L);
		var changed = new DiaryLocationState(10L, 1L, 2L, 3L, 37, 127, "공원", LocationSource.MANUAL, null, 8, 0L);
		assertThat(DiaryLocation.assessReconciliation(changed, observed, value)).isEqualTo(DiaryLocation.ApplyDecision.STALE);
		var correctedAtSameRevision = new DiaryLocationState(10L, 1L, 2L, 3L, 37, 127, "공원", LocationSource.MANUAL, null, 7, 1L);
		assertThat(DiaryLocation.assessReconciliation(correctedAtSameRevision, observed, null))
			.isEqualTo(DiaryLocation.ApplyDecision.STALE);
		assertThat(DiaryLocation.assessReconciliation(null, observed, null)).isEqualTo(DiaryLocation.ApplyDecision.STALE);
		assertThat(DiaryLocation.assessReconciliation(observed, observed, null)).isEqualTo(DiaryLocation.ApplyDecision.APPLIED);
		assertThat(DiaryLocation.assessReconciliation(null, null, null)).isEqualTo(DiaryLocation.ApplyDecision.DUPLICATE);
		assertThat(DiaryLocation.assessReconciliation(null, null, value)).isEqualTo(DiaryLocation.ApplyDecision.APPLIED);
	}

}
