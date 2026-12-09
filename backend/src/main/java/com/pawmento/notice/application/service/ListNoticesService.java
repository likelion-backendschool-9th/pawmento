package com.pawmento.notice.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.notice.application.port.in.ListNoticesUseCase;
import com.pawmento.notice.application.port.in.NoticeCursor;
import com.pawmento.notice.application.port.in.NoticeResult;
import com.pawmento.notice.application.port.in.NoticeSlice;
import com.pawmento.notice.application.port.out.NoticePort;
import com.pawmento.notice.domain.Notice;

import lombok.RequiredArgsConstructor;

// 회원 목록은 커서로 이어 읽는다. 한 건 더 읽어 다음 묶음이 있는지 본다 (#1065-R4)
@Service
@RequiredArgsConstructor
class ListNoticesService implements ListNoticesUseCase {
	private final NoticePort notices;

	@Override
	@Transactional(readOnly = true)
	public NoticeSlice list(NoticeCursor cursor) {
		List<Notice> rows = cursor == null ? notices.olderThan(null, null, NoticeSlice.SIZE + 1)
				: notices.olderThan(cursor.createdAt(), cursor.noticeId(), NoticeSlice.SIZE + 1);
		boolean more = rows.size() > NoticeSlice.SIZE;
		List<Notice> items = more ? rows.subList(0, NoticeSlice.SIZE) : rows;
		NoticeCursor next = null;
		if (more) {
			Notice last = items.get(items.size() - 1);
			next = new NoticeCursor(last.createdAt(), last.id());
		}
		return new NoticeSlice(items.stream().map(NoticeResult::from).toList(), next);
	}
}
