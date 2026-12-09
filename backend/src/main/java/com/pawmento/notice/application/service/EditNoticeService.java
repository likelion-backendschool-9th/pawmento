package com.pawmento.notice.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.notice.application.exception.NoticeNotFoundException;
import com.pawmento.notice.application.port.in.EditNoticeCommand;
import com.pawmento.notice.application.port.in.EditNoticeUseCase;
import com.pawmento.notice.application.port.in.NoticeResult;
import com.pawmento.notice.application.port.out.CheckNoticeAdminAccessPort;
import com.pawmento.notice.application.port.out.NoticePort;
import com.pawmento.notice.domain.NoticeText;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 고치면 마지막으로 고친 관리자와 시각을 새로 쓰고 작성 시각은 두며, 같은 내용으로 고쳐도 성공이다 (#1065-R2)
@Slf4j
@Service
@RequiredArgsConstructor
class EditNoticeService implements EditNoticeUseCase {
	private final CheckNoticeAdminAccessPort access;
	private final NoticePort notices;
	private final Clock clock;

	@Override
	@Transactional
	public NoticeResult edit(EditNoticeCommand command) {
		access.requireAdmin(command.adminId());
		String title = NoticeText.title(command.title());
		String body = NoticeText.body(command.body());
		// 읽은 뒤 다른 관리자가 먼저 커밋했으면 조건부 갱신이 아무 행도 바꾸지 못한다
		if (!notices.edit(command.noticeId(), command.version(), title, body, command.adminId(),
				clock.instant().truncatedTo(ChronoUnit.MICROS))) {
			throw NoticeChanges.failure(notices, command.noticeId());
		}
		log.info("관리자 {}가 공지 {}를 고쳤습니다.", command.adminId(), command.noticeId());
		return NoticeResult.from(notices.findById(command.noticeId()).orElseThrow(NoticeNotFoundException::new));
	}
}
