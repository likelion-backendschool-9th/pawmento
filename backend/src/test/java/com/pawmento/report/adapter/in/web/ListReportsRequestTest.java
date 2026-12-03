package com.pawmento.report.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.report.adapter.in.web.exception.InvalidReportListRequestException;

class ListReportsRequestTest {
	@Test
	@DisplayName("#92-S5 비었거나 형식·범위가 잘못된 상태·크기·커서는 목록 입력 오류다")
	void rejectsInvalidListConditions() {
		for (String status : new String[] {"", "pending", "OPEN"}) {
			expectInvalid(new ListReportsRequest(status, null, null), "status는 PENDING, RESOLVED, DISMISSED 중 하나여야 해요.");
		}
		for (String size : new String[] {"", "0", "-1", "51", "2.0", "a", "9223372036854775808"}) {
			expectInvalid(new ListReportsRequest(null, size, null), "size는 1 이상 50 이하의 정수여야 해요.");
		}
		for (String cursor : new String[] {"", "0", "-1", " 2", "+2", "1e3", "9223372036854775808"}) {
			expectInvalid(new ListReportsRequest(null, null, cursor), "cursor는 양의 정수 신고 ID여야 해요.");
		}
	}

	private void expectInvalid(ListReportsRequest request, String message) {
		assertThatThrownBy(request::toQuery)
				.as("목록 조회 조건 %s", request)
				.isInstanceOf(InvalidReportListRequestException.class)
				.hasMessage(message);
	}
}
