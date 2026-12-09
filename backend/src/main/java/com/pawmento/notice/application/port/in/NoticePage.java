package com.pawmento.notice.application.port.in;

import java.util.List;

// 관리자 목록의 페이지 번호 방식. 페이지는 0부터 센다 (#1065-R3)
public record NoticePage(List<NoticeResult> items, int page, int size, long totalElements, long totalPages) {
	public static final int SIZE = 20;
	// Spring Data JPA는 오프셋(page × SIZE)을 int로 바꾸고 넘치면 거부한다. 그 전에 400으로 거절할 마지막 페이지다
	public static final int MAX_PAGE = Integer.MAX_VALUE / SIZE;

	public NoticePage {
		items = List.copyOf(items);
	}
}
