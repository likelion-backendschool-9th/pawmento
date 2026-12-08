package com.pawmento.inquiry.adapter.out.member;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.exception.InquiryAdminDeniedException;
import com.pawmento.inquiry.application.port.out.RevokeMemberLocationConsentPort;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.exception.OperatorAccessDeniedException;
import com.pawmento.member.application.port.in.InquiryLocationRevocationResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentForInquiryCommand;
import com.pawmento.member.application.port.in.RevokeLocationConsentForInquiryUseCase;

import lombok.RequiredArgsConstructor;

// member의 문의 철회 유스케이스를 부른다 (#956-R6). 탈퇴했거나 없는 회원은 MEMBER_NOT_FOUND로 바꾼다
@Component
@RequiredArgsConstructor
class InquiryLocationRevocationAdapter implements RevokeMemberLocationConsentPort {
	private final RevokeLocationConsentForInquiryUseCase revocations;

	@Override
	public Result revoke(Long adminId, Long memberId, boolean eraseStoredLocations, UUID requestId,
			long expectedRevision) {
		InquiryLocationRevocationResult result;
		try {
			result = revocations.revoke(new RevokeLocationConsentForInquiryCommand(adminId, memberId,
					eraseStoredLocations, requestId, expectedRevision));
		} catch (MemberNotFoundException withdrawn) {
			return Result.of(Outcome.MEMBER_NOT_FOUND);
		} catch (OperatorAccessDeniedException denied) {
			throw new InquiryAdminDeniedException();
		}
		if (result.outcome() == InquiryLocationRevocationResult.Outcome.STALE) return Result.of(Outcome.STALE);
		return new Result(Outcome.ACCEPTED, result.revocationId(),
				result.revocationStatus() == null ? null : result.revocationStatus().name(), result.processedBy(),
				result.processedAt());
	}
}
