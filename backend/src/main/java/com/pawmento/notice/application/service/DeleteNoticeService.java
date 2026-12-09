package com.pawmento.notice.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.notice.application.port.in.DeleteNoticeCommand;
import com.pawmento.notice.application.port.in.DeleteNoticeUseCase;
import com.pawmento.notice.application.port.out.CheckNoticeAdminAccessPort;
import com.pawmento.notice.application.port.out.NoticePort;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 행을 지운다(하드 삭제). 다른 관리자가 막 고친 공지를 이전 화면에서 지우지 않도록 version을 본다 (#1065-R2)
@Slf4j
@Service
@RequiredArgsConstructor
class DeleteNoticeService implements DeleteNoticeUseCase {
	private final CheckNoticeAdminAccessPort access;
	private final NoticePort notices;

	@Override
	@Transactional
	public void delete(DeleteNoticeCommand command) {
		access.requireAdmin(command.adminId());
		if (!notices.delete(command.noticeId(), command.version()))
			throw NoticeChanges.failure(notices, command.noticeId());
		log.info("관리자 {}가 공지 {}를 지웠습니다.", command.adminId(), command.noticeId());
	}
}
