package com.pawmento.inquiry.domain;

import java.time.Instant;

// 회원이 보낸 문의 한 건과 그 답변 (#956-R1·R4). 답변은 문의당 하나이고 고칠 수 있다
public record Inquiry(Long id, Long memberId, InquiryCategory category, String title, String content,
		InquiryStatus status, String answer, Long answeredBy, Instant answeredAt, Instant createdAt, long version) {

	public static Inquiry submit(Long memberId, String category, String title, String content, Instant now) {
		InquiryCategory accepted = InquiryCategory.acceptForSubmit(category);
		return new Inquiry(null, memberId, accepted, InquiryText.title(title), InquiryText.content(content),
				InquiryStatus.WAITING, null, null, null, now, 0);
	}
}
