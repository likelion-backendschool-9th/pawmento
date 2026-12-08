package com.pawmento.inquiry.application.port.out;

import java.util.List;

import com.pawmento.inquiry.domain.Inquiry;
import com.pawmento.inquiry.domain.InquiryStatus;

// 내 문의는 최신순, 관리자 목록은 답변 대기면 오래된 순·나머지는 최신순이다 (#956-R2·R3)
public interface LoadInquiryPagePort {
	Slice ofMember(Long memberId, int page, int size);

	Slice forAdmin(InquiryStatus status, int page, int size);

	record Slice(List<Inquiry> items, long totalElements) {
		public Slice {
			items = List.copyOf(items);
		}
	}
}
