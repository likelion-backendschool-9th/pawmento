package com.pawmento.notice.application.port.in;

import java.time.Instant;

import com.pawmento.notice.domain.Notice;

// 관리자 항목 그대로다. 회원 응답은 웹 어댑터가 관리자 ID와 version을 빼고 만든다 (#1065-R3·R4)
public record NoticeResult(Long noticeId, String title, String body, Instant createdAt, Long createdBy,
		Instant updatedAt, Long updatedBy, long version) {

	public static NoticeResult from(Notice notice) {
		return new NoticeResult(notice.id(), notice.title(), notice.body(), notice.createdAt(), notice.createdBy(),
				notice.updatedAt(), notice.updatedBy(), notice.version());
	}
}
