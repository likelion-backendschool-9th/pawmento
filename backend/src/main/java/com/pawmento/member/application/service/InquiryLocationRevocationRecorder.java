package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.LocationRevocationKeyConflictException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.InquiryLocationRevocationResult;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentCommand;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentForInquiryCommand;
import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LocationRevocationJob;
import com.pawmento.member.application.port.out.LocationRevocationRequest;
import com.pawmento.member.application.port.out.LocationRevocationRequestPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.LocationRevocationStatus;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 문의 철회의 수락 트랜잭션 (#956-R6). 회원 행을 잠근 뒤 요청 ID 기록 → 세대 → 철회 순서로 본다.
// 철회와 요청 ID 기록을 같은 트랜잭션에 남겨, 철회는 됐는데 기록이 없는 상태를 만들지 않는다
@Component
@RequiredArgsConstructor
class InquiryLocationRevocationRecorder {

	private final LoadMemberPort loadMemberPort;

	private final SaveMemberPort saveMemberPort;

	private final DeleteLocationUsagePort deleteLocationUsagePort;

	private final LoadLocationRevocationPort loadLocationRevocationPort;

	private final LocationRevocationRequestPort requests;

	private final LocationRevocationAcceptor locationRevocationAcceptor;

	private final Clock clock;

	// 동의만 철회한다. 회원의 개인 철회와 같지만, 같은 잠금 안에서 접수 때 세대와 지금 세대가 같은지 먼저 본다
	@Transactional
	public InquiryLocationRevocationResult revokeConsent(RevokeLocationConsentForInquiryCommand command) {
		Member member = loadActive(command.memberId());
		Optional<InquiryLocationRevocationResult> recorded = recorded(command);
		if (recorded.isPresent()) {
			return recorded.get();
		}
		if (member.getLocationConsentRevision() != command.expectedRevision()) {
			return InquiryLocationRevocationResult.stale();
		}
		member.revokeLocationConsent();
		saveMemberPort.save(member);
		deleteLocationUsagePort.deleteOf(member.getId());
		return record(command, null);
	}

	// 전체 철회. 회원 위치 게이트 안에서 부른다. 같은 세대의 작업이 이미 있으면 Acceptor가 그 작업을 돌려주고,
	// 이번 요청 ID로 그 작업을 가리키는 기록을 남긴다. 그래야 재시도 전에 회원이 재동의해도 STALE이 되지 않는다
	@Transactional
	public InquiryLocationRevocationResult revokeAll(RevokeLocationConsentForInquiryCommand command) {
		loadActive(command.memberId());
		Optional<InquiryLocationRevocationResult> recorded = recorded(command);
		if (recorded.isPresent()) {
			return recorded.get();
		}
		RevokeAllLocationConsentResult accepted = locationRevocationAcceptor.accept(new RevokeAllLocationConsentCommand(
				command.memberId(), command.requestId(), command.expectedRevision()));
		if (accepted.outcome() == RevokeAllLocationConsentResult.Outcome.STALE_CONSENT_REVISION) {
			return InquiryLocationRevocationResult.stale();
		}
		return record(command, accepted.revocationId());
	}

	// 같은 요청 ID의 재시도는 세대나 작업을 보기 전에 최초 결과를 돌려준다. 작업 상태는 지금 값이다
	private Optional<InquiryLocationRevocationResult> recorded(RevokeLocationConsentForInquiryCommand command) {
		return requests.find(command.requestId()).map(request -> {
			if (!request.memberId().equals(command.memberId())) {
				throw new LocationRevocationKeyConflictException();
			}
			return result(request);
		});
	}

	private InquiryLocationRevocationResult record(RevokeLocationConsentForInquiryCommand command, Long revocationId) {
		LocationRevocationRequest request = new LocationRevocationRequest(command.requestId(), command.memberId(),
				revocationId, command.operatorId(), Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
		requests.save(request);
		return result(request);
	}

	private InquiryLocationRevocationResult result(LocationRevocationRequest request) {
		LocationRevocationStatus status = request.revocationId() == null ? null
				: loadLocationRevocationPort.findById(request.revocationId())
					.map(LocationRevocationJob::status)
					.orElse(null);
		return new InquiryLocationRevocationResult(InquiryLocationRevocationResult.Outcome.ACCEPTED,
				request.revocationId(), status, request.processedBy(), request.processedAt());
	}

	// 잠그고 읽어 그 사이 커밋된 탈퇴를 덮지 않는다. 탈퇴했으면 아무것도 바꾸지 않는다 (LocationConsentService와 같음)
	private Member loadActive(Long memberId) {
		Member member = loadMemberPort.loadForConsent(memberId).orElseThrow(MemberNotFoundException::new);
		if (member.isWithdrawn()) {
			throw new MemberNotFoundException();
		}
		return member;
	}
}
