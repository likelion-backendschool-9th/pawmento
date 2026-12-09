package com.pawmento.notice.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.pawmento.notice.domain.Notice;

// 목록은 최신 작성순(작성 시각, 같으면 ID 내림차순)이다 (#1065-R3·R4)
public interface NoticePort {
	Notice save(Notice notice);

	Optional<Notice> findById(Long noticeId);

	Page page(int page, int size);

	// 기준보다 오래된 공지를 limit건까지 읽는다. 기준이 null이면 맨 앞부터다
	List<Notice> olderThan(Instant createdAt, Long noticeId, int limit);

	// id와 기대 version이 맞을 때만 고치고 version을 1 올린다. 바꿨으면 true
	boolean edit(Long noticeId, long expectedVersion, String title, String body, Long updatedBy, Instant updatedAt);

	// id와 기대 version이 맞을 때만 지운다. 지웠으면 true
	boolean delete(Long noticeId, long expectedVersion);

	boolean exists(Long noticeId);

	record Page(List<Notice> items, long totalElements) {
		public Page {
			items = List.copyOf(items);
		}
	}
}
