package com.pawmento.inquiry.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.pawmento.inquiry.application.port.in.AdminInquiryResult;
import com.pawmento.inquiry.application.port.in.AdminInquiryResult.LocationRevocation;
import com.pawmento.inquiry.application.port.in.InquiryPage;

// 관리자 문의 상세. 목록 항목(Item)에 내용·답변·답변한 관리자·version을 더한다 (#956-R3).
// locationRevocation은 위치 철회 문의일 때만 있고, 처리 전이면 eraseStoredLocations 말고는 null이다 (#956-R6)
record AdminInquiryResponse(Long inquiryId, String category, String title, String content, Sender member,
		Instant createdAt, String status, String answer, Long answeredBy, Instant answeredAt, long version,
		LocationRevocation locationRevocation) {

	static AdminInquiryResponse from(AdminInquiryResult result) {
		return new AdminInquiryResponse(result.inquiryId(), result.category(), result.title(), result.content(),
				Sender.from(result), result.createdAt(), result.status(), result.answer(), result.answeredBy(),
				result.answeredAt(), result.version(), result.locationRevocation());
	}

	// 탈퇴 처리 중이거나 없는 회원은 닉네임·태그가 null이고 withdrawn이 true다. 화면은 "탈퇴한 회원"으로 보인다
	record Sender(Long memberId, String nickname, String tag, boolean withdrawn) {
		static Sender from(AdminInquiryResult result) {
			return new Sender(result.memberId(), result.nickname(), result.tag(), result.memberWithdrawn());
		}
	}

	record Item(Long inquiryId, String category, String title, Sender member, Instant createdAt, String status,
			Instant answeredAt) {
		static Item from(AdminInquiryResult result) {
			return new Item(result.inquiryId(), result.category(), result.title(), Sender.from(result),
					result.createdAt(), result.status(), result.answeredAt());
		}
	}

	record Page(List<Item> items, int page, int size, long totalElements, long totalPages) {
		static Page from(InquiryPage<AdminInquiryResult> result) {
			return new Page(result.items().stream().map(Item::from).toList(), result.page(), result.size(),
					result.totalElements(), result.totalPages());
		}
	}
}
