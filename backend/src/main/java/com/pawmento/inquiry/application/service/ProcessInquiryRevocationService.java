package com.pawmento.inquiry.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.pawmento.inquiry.application.port.in.InquiryRevocationResult;
import com.pawmento.inquiry.application.port.in.ProcessInquiryRevocationCommand;
import com.pawmento.inquiry.application.port.in.ProcessInquiryRevocationUseCase;
import com.pawmento.inquiry.application.port.out.CheckInquiryAdminAccessPort;
import com.pawmento.inquiry.application.port.out.RevokeMemberLocationConsentPort;
import com.pawmento.inquiry.domain.Inquiry;

import lombok.RequiredArgsConstructor;

// 위치 철회 문의 처리 (#956-R6). 전체 철회는 회원 위치 게이트를 잡아 활성 트랜잭션 안에서 부를 수 없으므로,
// 준비 트랜잭션 → 트랜잭션 밖 member 호출 → 결과 트랜잭션의 세 단계로 나눈다.
// 결과 저장이 실패해도 요청 ID가 먼저 커밋되어 있어, 다시 누르면 같은 요청 ID로 member가 최초 결과를 돌려준다
@Service
@RequiredArgsConstructor
class ProcessInquiryRevocationService implements ProcessInquiryRevocationUseCase {
	private static final Logger log = LoggerFactory.getLogger(ProcessInquiryRevocationService.class);

	private final CheckInquiryAdminAccessPort access;
	private final InquiryRevocationSteps steps;
	private final RevokeMemberLocationConsentPort members;
	private final Clock clock;

	@Override
	public InquiryRevocationResult process(ProcessInquiryRevocationCommand command) {
		access.requireAdmin(command.adminId());
		Inquiry prepared = steps.prepare(command.inquiryId());
		// 처리 결과가 있으면 member를 부르지 않는다. 보류된 문의도 다시 처리하지 않는다
		if (prepared.revocation() != null) return InquiryRevocationResult.of(prepared);
		var result = members.revoke(command.adminId(), prepared.memberId(), prepared.eraseStoredLocations(),
				prepared.revocationRequestId(), prepared.consentRevision());
		Inquiry recorded = steps.record(prepared.id(), result, command.adminId(),
				clock.instant().truncatedTo(ChronoUnit.MICROS));
		log.info("관리자 {}가 문의 {}의 위치 철회를 처리했습니다. 회원 {}, 결과 {}", command.adminId(), recorded.id(),
				recorded.memberId(), recorded.revocation().outcome());
		return InquiryRevocationResult.of(recorded);
	}
}
