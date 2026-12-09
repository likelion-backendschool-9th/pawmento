package com.pawmento.notice.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.notice.application.port.in.ListAdminNoticesUseCase;
import com.pawmento.notice.application.port.in.NoticePage;
import com.pawmento.notice.application.port.in.NoticeResult;
import com.pawmento.notice.application.port.out.CheckNoticeAdminAccessPort;
import com.pawmento.notice.application.port.out.NoticePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class ListAdminNoticesService implements ListAdminNoticesUseCase {
	private final CheckNoticeAdminAccessPort access;
	private final NoticePort notices;

	@Override
	@Transactional(readOnly = true)
	public NoticePage list(Long adminId, int page) {
		access.requireAdmin(adminId);
		var slice = notices.page(page, NoticePage.SIZE);
		long total = slice.totalElements();
		return new NoticePage(slice.items().stream().map(NoticeResult::from).toList(), page, NoticePage.SIZE, total,
				(total + NoticePage.SIZE - 1) / NoticePage.SIZE);
	}
}
