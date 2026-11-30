package com.pawmento.map.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 시나리오는 docs/map/animal-places.md(#172-S6)에 있다
class PlacePhoneTest {

	// 원본 번호, 주소, 저장할 번호(null은 걸 수 있는 번호로 저장하지 않음). 내선·설명의 숫자를 본 번호에 합치면
	// 0273390061 → 02-7339-0061처럼 우연히 길이가 맞는 다른 번호가 되므로, 확신할 수 없으면 없음이다
	private static final String[][] CASES = {
			{ "0222733233", null, "02-2273-3233" },
			{ "027339006", null, "02-733-9006" },
			{ "36728441", "서울특별시 종로구 대학로 1", "02-3672-8441" },
			{ "36728441", "경기도 성남시 분당구 1", null },
			{ "36728441", null, null },
			{ "36728441", "", null },
			{ null, null, null },
			{ "", null, null },
			{ "   ", null, null },
			{ "없음", null, null },
			{ "02-2273-3233", null, "02-2273-3233" },
			{ "031-123-4567", null, "031-123-4567" },
			{ "031-1234-5678", null, "031-1234-5678" },
			{ " (02) 2273 3233 ", null, "02-2273-3233" },
			{ "0511234567", null, "051-123-4567" },
			{ "05112345678", null, "051-1234-5678" },
			{ "01012345678", null, "010-1234-5678" },
			{ "07012345678", null, "070-1234-5678" },
			{ "1234567890", null, null },
			{ "02123", null, null },
			{ "0212345678901", null, null },
			{ "02123456789", null, null },
			{ "031123456", null, null },
			{ "02-733-9006 (내선 1)", null, null },
			{ "031-123-4567 내선 8", null, null },
			{ "02-733-9006 (1)", null, null },
			{ "02-733-9006,1", null, null },
			{ "02-733-9006 / 1", null, null },
			{ "02-733-9006~7", null, null },
			{ "02-733-9006 031-123-4567", null, null },
			{ "02-733-9006/031-123-4567", null, null },
			{ "02-73-39-006", null, null },
			{ "02.733.9006", null, null },
			{ "tel 02-733-9006", null, null },
			{ "02-733-9006", null, "02-733-9006" },
			{ "02 733 9006", null, "02-733-9006" },
			{ "(02)733-9006", null, "02-733-9006" },
			{ "(031) 123-4567", null, "031-123-4567" },
			{ "3672-8441", "서울특별시 종로구", "02-3672-8441" },
			{ "3672-8441", "경기도 성남시", null },
	};

	@Test
	@DisplayName("#172-S6 걸 수 있는 번호는 지역번호에 맞춰 하이픈을 붙이고(8자리는 서울 주소일 때만 02), 빈 값·0으로 시작하지 않거나 자릿수가 맞지 않는 번호·내선이나 설명이 붙은 번호는 없음이다")
	void normalizes() {
		for (String[] c : CASES) {
			assertThat(PlacePhone.normalize(c[0], c[1])).as("번호=%s, 주소=%s", c[0], c[1]).isEqualTo(c[2]);
		}
	}

}
