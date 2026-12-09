package com.pawmento.notice.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.notice.application.exception.NoticeNotFoundException;
import com.pawmento.notice.application.port.in.GetAdminNoticeUseCase;
import com.pawmento.notice.application.port.in.NoticeResult;
import com.pawmento.notice.application.port.out.CheckNoticeAdminAccessPort;
import com.pawmento.notice.application.port.out.NoticePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetAdminNoticeService implements GetAdminNoticeUseCase {
	private final CheckNoticeAdminAccessPort access;
	private final NoticePort notices;

	@Override
	@Transactional(readOnly = true)
	public NoticeResult get(Long adminId, Long noticeId) {
		access.requireAdmin(adminId);
		return NoticeResult.from(notices.findById(noticeId).orElseThrow(NoticeNotFoundException::new));
	}
}
