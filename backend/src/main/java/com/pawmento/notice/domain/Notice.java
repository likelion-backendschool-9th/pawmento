package com.pawmento.notice.domain;

import java.time.Instant;

// 관리자가 쓴 공지 한 건 (#1065-R1·R2). 저장하면 바로 게시되고 비공개 상태는 없다.
// 고친 적이 없으면 updatedAt·updatedBy는 null이다
public record Notice(Long id, String title, String body, Instant createdAt, Long createdBy, Instant updatedAt,
		Long updatedBy, long version) {

	public static Notice write(String title, String body, Long adminId, Instant now) {
		return new Notice(null, NoticeText.title(title), NoticeText.body(body), now, adminId, null, null, 0);
	}
}
