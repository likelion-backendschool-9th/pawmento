package com.pawmento.inquiry.application.port.in;

import java.util.List;

// 페이지 번호 방식 목록. 페이지는 0부터 센다 (#956-R2·R3)
public record InquiryPage<T>(List<T> items, int page, int size, long totalElements, long totalPages) {
	// 내 문의 내역과 관리자 목록 모두 한 페이지는 20건이다
	public static final int SIZE = 20;
	// Spring Data JPA는 오프셋(page × SIZE)을 int로 바꾸고 넘치면 거부한다. 그 전에 400으로 거절할 마지막 페이지다 (PR #976 리뷰)
	public static final int MAX_PAGE = Integer.MAX_VALUE / SIZE;

	public InquiryPage {
		items = List.copyOf(items);
	}
}
