package com.pawmento.notice.adapter.in.web;

import static com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException.CURSOR;
import static com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException.PAGE;
import static com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException.VERSION;

import java.util.Set;

import com.pawmento.global.web.RawQuery;
import com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException;
import com.pawmento.notice.application.port.in.NoticeCursor;
import com.pawmento.notice.application.port.in.NoticePage;

// 관리자 목록의 page, 회원 목록의 cursor, 지우기의 version. 틀린 값은 400으로 거절한다 (#1065-R2~R4)
final class NoticeQueryParameters {
	private NoticeQueryParameters() {
	}

	static int page(String raw) {
		String page = RawQuery.parse(raw, Set.of("page"), (key, problem) -> new InvalidNoticeRequestException(PAGE))
			.get("page");
		if (page == null) return 0;
		if (!page.matches("[0-9]{1,10}")) throw new InvalidNoticeRequestException(PAGE);
		long value = Long.parseLong(page);
		if (value > NoticePage.MAX_PAGE) throw new InvalidNoticeRequestException(PAGE);
		return (int) value;
	}

	// 없으면 첫 묶음(null)이다
	static NoticeCursor cursor(String raw) {
		String cursor = RawQuery.parse(raw, Set.of("cursor"),
				(key, problem) -> new InvalidNoticeRequestException(CURSOR)).get("cursor");
		return cursor == null ? null : NoticeCursors.decode(cursor);
	}

	static long version(String raw) {
		String version = RawQuery.parse(raw, Set.of("version"),
				(key, problem) -> new InvalidNoticeRequestException(VERSION)).get("version");
		if (version == null || !version.matches("[0-9]{1,18}")) throw new InvalidNoticeRequestException(VERSION);
		return Long.parseLong(version);
	}
}
