package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.ConsentOutdatedException;
import com.pawmento.member.application.exception.InvalidOperatorRevocationException;
import com.pawmento.member.application.exception.LocationConsentChangedException;
import com.pawmento.member.application.exception.LocationConsentRequiredException;
import com.pawmento.member.application.exception.LocationRevocationInProgressException;
import com.pawmento.member.application.exception.LocationRevocationKeyConflictException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.AgreeLocationConsentCommand;
import com.pawmento.member.application.port.in.AgreeLocationConsentUseCase;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;
import com.pawmento.member.application.port.in.GetFamilyLocationReadPolicyUseCase;
import com.pawmento.member.application.port.in.MemberLocationGateUseCase;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentCommand;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LocationRevocationRequest;
import com.pawmento.member.application.port.out.LocationRevocationRequestPort;
import com.pawmento.member.application.port.out.RecordConsentPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;
import com.pawmento.member.domain.LocationRevocationStatus;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.exception.InvalidLocationConsentException;

import lombok.RequiredArgsConstructor;

// 위치정보 이용약관 동의·철회와, 다른 도메인이 위치 기능 전에 묻는 동의 확인 (#506 작업 순서 7)
@Service
@RequiredArgsConstructor
public class LocationConsentService
		implements AgreeLocationConsentUseCase, RevokeLocationConsentUseCase, CheckLocationConsentUseCase {

	private final LoadMemberPort loadMemberPort;

	private final SaveMemberPort saveMemberPort;

	private final RecordConsentPort recordConsentPort;

	private final DeleteLocationUsagePort deleteLocationUsagePort;

	private final LoadLocationRevocationPort loadLocationRevocationPort;

	private final LocationRevocationRequestPort revocationRequests;

	private final MemberLocationGateUseCase memberLocationGate;

	private final LocationRevocationAcceptor locationRevocationAcceptor;

	private final GetFamilyLocationReadPolicyUseCase familyLocation;

	private final Clock clock;

	// #506-S14 버전이 없으면 400, 지금 버전이 아니면 409(S4와 같음). 동의 버전과 LOCATION 이력을 한 트랜잭션에 남긴다
	@Override
	@Transactional
	public void agree(AgreeLocationConsentCommand command) {
		int current = ConsentPolicy.itemVersion(ConsentItem.LOCATION);
		if (command.version() == null) {
			throw new InvalidLocationConsentException();
		}
		if (command.version() != current) {
			throw new ConsentOutdatedException();
		}
		Member member = loadActive(command.memberId());
		// 전체 철회의 파기가 끝나기 전에는 다시 동의하지 않는다. 새 위치와 파기할 위치가 섞이지 않게 한다 (#597-S5)
		if (loadLocationRevocationPort.latestStatus(member.getId()) == LocationRevocationStatus.PROCESSING) {
			throw new LocationRevocationInProgressException();
		}
		member.agreeLocationConsent(current);
		saveMemberPort.save(member);
		recordConsentPort.record(member.getId(), EnumSet.of(ConsentItem.LOCATION), Instant.now(clock));
	}

	// #506-S16 동의 버전만 지우고 동의 이력은 남긴다. 저장된 위치의 파기는 #597의 전체 철회 작업이 맡는다.
	// 회원 행을 잠그므로, 동의 확인(for share)을 통과한 위치 저장이 있으면 그 커밋을 기다린다.
	// 확인자료는 같은 트랜잭션에서 지운다. #597 공통 철회 작업이 생기면 그 작업으로 옮긴다 (#510-R4, 위치정보법 제24조 제4항)
	@Override
	@Transactional
	public void revoke(Long memberId) {
		revoke(loadActive(memberId), clock.instant());
	}

	@Transactional
	public void revokeByOperator(Long operatorId, Long memberId, UUID requestId) {
		Member member = loadActive(memberId);
		Optional<LocationRevocationRequest> recorded = revocationRequests.find(requestId);
		if (recorded.isPresent()) {
			LocationRevocationRequest request = recorded.get();
			if (!request.memberId().equals(memberId)
					|| request.source() != LocationRevocationRequest.Source.OPERATOR_MAIL
					|| request.revocationId() != null) {
				throw new LocationRevocationKeyConflictException();
			}
			return;
		}
		// 요청 기록 없이 파기 작업만 남긴 기존 전체 철회 키도 동의 철회로 바꿀 수 없다.
		if (loadLocationRevocationPort.findByKey(memberId, requestId).isPresent()) {
			throw new LocationRevocationKeyConflictException();
		}
		if (familyLocation.get().accountBased()) {
			throw InvalidOperatorRevocationException.confirmedTargetRequired();
		}
		// 회원 행을 잠근 트랜잭션에서 철회와 요청 ID를 함께 기록한다. 재시도는 재동의 뒤에도 위에서 끝난다.
		Instant now = clock.instant();
		revoke(member, now);
		revocationRequests.save(new LocationRevocationRequest(requestId, memberId,
				LocationRevocationRequest.Outcome.ACCEPTED, null, operatorId, now,
				LocationRevocationRequest.Source.OPERATOR_MAIL));
	}

	private void revoke(Member member, Instant now) {
		member.revokeLocationConsent(now);
		saveMemberPort.save(member);
		deleteLocationUsagePort.deleteOf(member.getId());
	}

	// 전체 철회는 회원 위치 게이트를 먼저 잡고, 수락 트랜잭션을 커밋한 뒤 게이트를 놓는다.
	// 게이트 안에서 진행 중인 외부 위치 전송이 끝난 뒤에 수락되고, 수락 뒤 온 이전 세대 요청은 게이트 안 재검사에서 걸러진다 (#597 경합 7)
	@Override
	public RevokeAllLocationConsentResult revokeAll(RevokeAllLocationConsentCommand command) {
		return memberLocationGate.execute(command.memberId(), () -> locationRevocationAcceptor.accept(command));
	}

	public RevokeAllLocationConsentResult revokeAllByOperator(Long operatorId, Long memberId, UUID requestId,
			Long expectedRevision) {
		return memberLocationGate.execute(memberId,
				() -> locationRevocationAcceptor.acceptByOperator(operatorId, memberId, requestId, expectedRevision));
	}

	// #506-S15 다른 도메인이 위치를 저장하기 전에, 저장과 같은 트랜잭션에서 부른다.
	// 회원 행을 공유 잠금(for share)으로 읽어 저장이 커밋될 때까지 철회(for update)가 기다리게 한다.
	// 철회가 커밋된 뒤에 이전 동의로 위치가 저장되는 일을 막는다 (#595 리뷰, #597 경합 2·3).
	// PostgreSQL은 읽기 전용 트랜잭션에서 for share를 거절하므로 readOnly를 두지 않는다
	@Override
	@Transactional
	public void requireConsent(Long memberId) {
		Member member = loadMemberPort.loadForShare(memberId).orElseThrow(MemberNotFoundException::new);
		if (member.needsLocationConsent()) {
			throw new LocationConsentRequiredException();
		}
	}

	// 게이트 안 재검사. 위 확인에 더해 처음 읽은 세대와 지금 세대가 같은지 본다 (#597 경합 1·3, #774)
	@Override
	@Transactional
	public void requireConsent(Long memberId, long expectedRevision) {
		Member member = loadMemberPort.loadForShare(memberId).orElseThrow(MemberNotFoundException::new);
		if (member.needsLocationConsent()) {
			throw new LocationConsentRequiredException();
		}
		if (member.getLocationConsentRevision() != expectedRevision) {
			throw new LocationConsentChangedException();
		}
	}

	// 잠그고 읽어 그 사이 커밋된 탈퇴를 덮지 않는다. 탈퇴했으면 저장하지 않는다 (AgreeConsentService와 같음)
	private Member loadActive(Long memberId) {
		Member member = loadMemberPort.loadForConsent(memberId).orElseThrow(MemberNotFoundException::new);
		if (member.isWithdrawn()) {
			throw new MemberNotFoundException();
		}
		return member;
	}

}
