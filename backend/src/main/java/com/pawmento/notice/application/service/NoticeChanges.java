package com.pawmento.notice.application.service;

import com.pawmento.notice.application.exception.NoticeConflictException;
import com.pawmento.notice.application.exception.NoticeNotFoundException;
import com.pawmento.notice.application.port.out.NoticePort;

// 조건부 고치기·지우기가 아무 행도 바꾸지 못했을 때: 공지가 없으면 404, 있으면 version이 달라 409다 (#1065-R2)
final class NoticeChanges {
	private NoticeChanges() {
	}

	static RuntimeException failure(NoticePort notices, Long noticeId) {
		return notices.exists(noticeId) ? new NoticeConflictException() : new NoticeNotFoundException();
	}
}
