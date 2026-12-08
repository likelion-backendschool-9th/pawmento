package com.pawmento.inquiry.domain;

import java.time.Instant;
import java.util.UUID;

// 회원이 보낸 문의 한 건과 그 답변 (#956-R1·R4). 답변은 문의당 하나이고 고칠 수 있다.
// 위치 철회 문의(R6)는 저장 위치 삭제 요청 여부, 접수 때 위치 동의 세대, 처리 요청 ID와 처리 결과를 함께 둔다.
// 다른 유형은 이 값들이 모두 null이다
public record Inquiry(Long id, Long memberId, InquiryCategory category, String title, String content,
		InquiryStatus status, String answer, Long answeredBy, Instant answeredAt, Instant createdAt, long version,
		Boolean eraseStoredLocations, Long consentRevision, UUID revocationRequestId, InquiryRevocation revocation) {

	public static Inquiry submit(Long memberId, InquiryCategory category, String title, String content,
			Instant now) {
		if (category == InquiryCategory.LOCATION_WITHDRAWAL) throw new IllegalArgumentException(category.name());
		return new Inquiry(null, memberId, category, InquiryText.title(title), InquiryText.content(content),
				InquiryStatus.WAITING, null, null, null, now, 0, null, null, null, null);
	}

	// 철회를 동의보다 어렵게 만들지 않도록 내용은 비워도 된다 (#956-R6, 개인정보 보호법 제38조 제4항)
	public static Inquiry submitLocationWithdrawal(Long memberId, String title, String content,
			boolean eraseStoredLocations, long consentRevision, Instant now) {
		return new Inquiry(null, memberId, InquiryCategory.LOCATION_WITHDRAWAL, InquiryText.title(title),
				InquiryText.optionalContent(content), InquiryStatus.WAITING, null, null, null, now, 0,
				eraseStoredLocations, consentRevision, null, null);
	}

	public boolean isLocationWithdrawal() {
		return category == InquiryCategory.LOCATION_WITHDRAWAL;
	}
}
