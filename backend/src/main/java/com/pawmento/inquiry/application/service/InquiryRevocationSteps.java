package com.pawmento.inquiry.application.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.inquiry.application.exception.InquiryNotFoundException;
import com.pawmento.inquiry.application.exception.InquiryNotLocationWithdrawalException;
import com.pawmento.inquiry.application.port.out.InquiryRevocationPort;
import com.pawmento.inquiry.application.port.out.RevokeMemberLocationConsentPort;
import com.pawmento.inquiry.domain.Inquiry;
import com.pawmento.inquiry.domain.InquiryRevocation;
import com.pawmento.inquiry.domain.InquiryRevocationOutcome;
import com.pawmento.inquiry.domain.InquiryStatus;

import lombok.RequiredArgsConstructor;

// 위치 철회 처리의 준비(1단계)와 결과(3단계) 트랜잭션 (#956-R6). 2단계 member 호출은 둘 사이 트랜잭션 밖에서 한다
@Component
@RequiredArgsConstructor
class InquiryRevocationSteps {
	private final InquiryRevocationPort revocations;

	// 이미 결과가 있으면 그대로 돌려주고, 요청 ID가 없으면 이때 한 번 만들어 커밋한다
	@Transactional
	public Inquiry prepare(Long inquiryId) {
		Inquiry inquiry = revocations.lock(inquiryId).orElseThrow(InquiryNotFoundException::new);
		if (!inquiry.isLocationWithdrawal()) throw new InquiryNotLocationWithdrawalException();
		if (inquiry.revocation() != null || inquiry.revocationRequestId() != null) return inquiry;
		UUID requestId = UUID.randomUUID();
		revocations.assignRequestId(inquiryId, requestId);
		return withRequestId(inquiry, requestId);
	}

	// 결과가 아직 없을 때만 저장한다. 다른 관리자가 먼저 저장했으면 그 결과를 돌려준다
	@Transactional
	public Inquiry record(Long inquiryId, RevokeMemberLocationConsentPort.Result result, Long adminId, Instant now) {
		Inquiry inquiry = revocations.lock(inquiryId).orElseThrow(InquiryNotFoundException::new);
		if (inquiry.revocation() != null) return inquiry;
		InquiryRevocation revocation = switch (result.outcome()) {
			// 처리 시각·처리자는 버튼을 누른 사람이 아니라 member가 돌려준 최초 값이다
			case ACCEPTED -> new InquiryRevocation(InquiryRevocationOutcome.ACCEPTED, result.processedAt(),
					result.processedBy(), result.revocationId(), result.revocationStatus());
			case STALE -> new InquiryRevocation(InquiryRevocationOutcome.ON_HOLD, now, adminId, null, null);
			// member가 탈퇴를 판정한 최초 값이 있으면 그것을 쓴다. 회원 행이 없는 경우만 지금 값이다
			case MEMBER_NOT_FOUND -> new InquiryRevocation(InquiryRevocationOutcome.MEMBER_NOT_FOUND,
					result.processedAt() != null ? result.processedAt() : now,
					result.processedBy() != null ? result.processedBy() : adminId, null, null);
		};
		// 탈퇴한 회원은 답을 볼 수 없으므로 답변 없이 종료한다
		InquiryStatus status = revocation.outcome() == InquiryRevocationOutcome.MEMBER_NOT_FOUND ? InquiryStatus.CLOSED
				: inquiry.status();
		revocations.record(inquiryId, revocation, status);
		return revocations.lock(inquiryId).orElseThrow(InquiryNotFoundException::new);
	}

	private static Inquiry withRequestId(Inquiry i, UUID requestId) {
		return new Inquiry(i.id(), i.memberId(), i.category(), i.title(), i.content(), i.status(), i.answer(),
				i.answeredBy(), i.answeredAt(), i.createdAt(), i.version(), i.eraseStoredLocations(),
				i.consentRevision(), requestId, i.revocation());
	}
}
