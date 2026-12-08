package com.pawmento.inquiry.application.port.in;

import java.time.Instant;

// 관리자가 보는 문의. 보낸 회원이 탈퇴 처리 중이거나 없으면 닉네임·태그가 null이고 memberWithdrawn이 true다 (#956-R3)
public record AdminInquiryResult(Long inquiryId, String category, String title, String content, Long memberId,
		String nickname, String tag, boolean memberWithdrawn, Instant createdAt, String status, String answer,
		Long answeredBy, Instant answeredAt, long version) {
}
