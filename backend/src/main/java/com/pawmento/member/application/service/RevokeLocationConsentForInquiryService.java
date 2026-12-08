package com.pawmento.member.application.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.OperatorAccessDeniedException;
import com.pawmento.member.application.port.in.InquiryLocationRevocationResult;
import com.pawmento.member.application.port.in.MemberLocationGateUseCase;
import com.pawmento.member.application.port.in.RevokeLocationConsentForInquiryCommand;
import com.pawmento.member.application.port.in.RevokeLocationConsentForInquiryUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.MemberRole;

import lombok.RequiredArgsConstructor;

// 문의하기로 받은 위치정보 동의 철회를 처리한다 (#956-R6, 위치정보 이용약관 제8조 ①·④).
// 메일 철회(RevokeLocationConsentByOperatorService)와 달리 버튼을 누른 때가 아니라 접수 때 세대로 철회하고,
// 동의만 철회하는 경로도 세대를 확인한다. 문의 뒤 회원이 다시 한 동의는 지우지 않고 STALE을 돌려준다
@Service
@RequiredArgsConstructor
public class RevokeLocationConsentForInquiryService implements RevokeLocationConsentForInquiryUseCase {

	private static final Logger log = LoggerFactory.getLogger(RevokeLocationConsentForInquiryService.class);

	private final LoadMemberPort loadMemberPort;

	private final MemberLocationGateUseCase memberLocationGate;

	private final InquiryLocationRevocationRecorder recorder;

	@Override
	public InquiryLocationRevocationResult revoke(RevokeLocationConsentForInquiryCommand command) {
		requireAdmin(command.operatorId());
		InquiryLocationRevocationResult result = command.eraseStoredLocations()
				? memberLocationGate.execute(command.memberId(), () -> recorder.revokeAll(command))
				: recorder.revokeConsent(command);
		log.info("관리자 {}가 문의로 받은 회원 {}의 위치정보 동의 철회를 처리했습니다. 요청 {}, 결과 {}, 작업 {}",
				command.operatorId(), command.memberId(), command.requestId(), result.outcome(), result.revocationId());
		return result;
	}

	// 쿠키의 역할이 아니라 지금 역할로 확인한다 (RevokeLocationConsentByOperatorService와 같음)
	private void requireAdmin(Long operatorId) {
		boolean admin = operatorId != null && loadMemberPort.loadById(operatorId)
			.filter(operator -> !operator.isWithdrawn() && operator.getRole() == MemberRole.ADMIN)
			.isPresent();
		if (!admin) {
			throw new OperatorAccessDeniedException();
		}
	}
}
