package com.pawmento.notice.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.notice.application.port.in.NoticeResult;
import com.pawmento.notice.application.port.in.WriteNoticeCommand;
import com.pawmento.notice.application.port.in.WriteNoticeUseCase;
import com.pawmento.notice.application.port.out.CheckNoticeAdminAccessPort;
import com.pawmento.notice.application.port.out.NoticePort;
import com.pawmento.notice.domain.Notice;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 저장하면 바로 게시된다 (#1065-R1). 로그에는 공지 ID와 관리자 ID만 남긴다 (#1065-R5)
@Slf4j
@Service
@RequiredArgsConstructor
class WriteNoticeService implements WriteNoticeUseCase {
	private final CheckNoticeAdminAccessPort access;
	private final NoticePort notices;
	private final Clock clock;

	@Override
	@Transactional
	public NoticeResult write(WriteNoticeCommand command) {
		access.requireAdmin(command.adminId());
		Notice saved = notices.save(Notice.write(command.title(), command.body(), command.adminId(),
				clock.instant().truncatedTo(ChronoUnit.MICROS)));
		log.info("관리자 {}가 공지 {}를 등록했습니다.", command.adminId(), saved.id());
		return NoticeResult.from(saved);
	}
}
