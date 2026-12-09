package com.pawmento.notice.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.pawmento.notice.application.port.in.NoticePage;
import com.pawmento.notice.application.port.in.NoticeResult;
import com.pawmento.notice.application.port.in.NoticeSlice;

final class NoticeResponse {
	private NoticeResponse() {
	}

	// 관리자 항목 (#1065-R3)
	record Admin(Long noticeId, String title, String body, Instant createdAt, Long createdBy, Instant updatedAt,
			Long updatedBy, long version) {
		static Admin from(NoticeResult result) {
			return new Admin(result.noticeId(), result.title(), result.body(), result.createdAt(), result.createdBy(),
					result.updatedAt(), result.updatedBy(), result.version());
		}
	}

	record AdminPage(List<Admin> items, int page, int size, long totalElements, long totalPages) {
		static AdminPage from(NoticePage page) {
			return new AdminPage(page.items().stream().map(Admin::from).toList(), page.page(), page.size(),
					page.totalElements(), page.totalPages());
		}
	}

	// 회원 항목은 작성·수정한 관리자 ID와 version을 넣지 않는다 (#1065-R4)
	record Member(Long noticeId, String title, String body, Instant createdAt, Instant updatedAt) {
		static Member from(NoticeResult result) {
			return new Member(result.noticeId(), result.title(), result.body(), result.createdAt(),
					result.updatedAt());
		}
	}

	record MemberSlice(List<Member> items, String nextCursor) {
		static MemberSlice from(NoticeSlice slice) {
			return new MemberSlice(slice.items().stream().map(Member::from).toList(),
					slice.next() == null ? null : NoticeCursors.encode(slice.next()));
		}
	}
}
