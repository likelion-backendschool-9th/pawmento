package com.pawmento.inquiry.application.port.in;

import java.util.List;

// 페이지 번호 방식 목록. 페이지는 0부터 센다 (#956-R2·R3)
public record InquiryPage<T>(List<T> items, int page, int size, long totalElements, long totalPages) {
	public InquiryPage {
		items = List.copyOf(items);
	}
}
