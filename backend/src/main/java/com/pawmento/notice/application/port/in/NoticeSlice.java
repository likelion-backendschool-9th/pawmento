package com.pawmento.notice.application.port.in;

import java.util.List;

// 회원 목록 한 묶음. 더 없으면 next는 null이다 (#1065-R4)
public record NoticeSlice(List<NoticeResult> items, NoticeCursor next) {
	public static final int SIZE = 20;

	public NoticeSlice {
		items = List.copyOf(items);
	}
}
