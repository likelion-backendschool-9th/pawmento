package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.InvalidOperatorRevocationException;
import com.pawmento.member.application.exception.LocationRevocationKeyConflictException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetFamilyLocationReadPolicyUseCase;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentCommand;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LoadMediaUpperAssetIdPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LocationRevocationJob;
import com.pawmento.member.application.port.out.LocationRevocationRequest;
import com.pawmento.member.application.port.out.LocationRevocationRequestPort;
import com.pawmento.member.application.port.out.SaveLocationRevocationPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 전체 철회의 수락 트랜잭션 (#597 공통 회원 동의와 API 경계, #774).
// LocationConsentService가 회원 위치 게이트를 잡은 뒤 부르고, 이 트랜잭션이 커밋된 뒤 게이트를 놓는다.
// 회원 행을 잠그고 시작하므로 같은 회원의 동의·철회·전체 철회는 줄을 선다
@Component
@RequiredArgsConstructor
class LocationRevocationAcceptor {

	private final LoadMemberPort loadMemberPort;

	private final SaveMemberPort saveMemberPort;

	private final DeleteLocationUsagePort deleteLocationUsagePort;

	private final LoadLocationRevocationPort loadLocationRevocationPort;

	private final LocationRevocationRequestPort revocationRequests;

	private final SaveLocationRevocationPort saveLocationRevocationPort;

	private final LoadMediaUpperAssetIdPort loadMediaUpperAssetIdPort;

	private final GetFamilyLocationReadPolicyUseCase familyLocation;

	private final Clock clock;

	@Transactional
	public RevokeAllLocationConsentResult accept(RevokeAllLocationConsentCommand command) {
		Member member = loadActive(command.memberId());
		// 같은 키의 재시도는 지금 세대를 보기 전에 원래 작업에 연결한다. 같은 키를 다른 세대에 쓰면 409
		Optional<LocationRevocationJob> sameKey =
				loadLocationRevocationPort.findByKey(member.getId(), command.idempotencyKey());
		if (sameKey.isPresent()) {
			if (sameKey.get().expectedRevision() != command.expectedRevision()) {
				throw new LocationRevocationKeyConflictException();
			}
			return accepted(sameKey.get());
		}
		return acceptWithoutKey(command, member);
	}

	@Transactional
	public RevokeAllLocationConsentResult acceptByOperator(Long operatorId, Long memberId, UUID requestId,
			Long expectedRevision) {
		Member member = loadActive(memberId);
		// 동의만 철회하는 경로와 같은 회원 행 잠금 아래 최초 처리 범위를 확인한다.
		var recorded = revocationRequests.find(requestId);
		if (recorded.isPresent()) {
			var request = recorded.get();
			if (!request.memberId().equals(member.getId())
					|| request.source() != LocationRevocationRequest.Source.OPERATOR_MAIL
					|| request.revocationId() == null) {
				throw new LocationRevocationKeyConflictException();
			}
			return loadLocationRevocationPort.findById(request.revocationId())
				.map(job -> replayOperatorJob(job, expectedRevision))
				.orElseThrow(() -> new IllegalStateException("기록된 위치정보 파기 작업을 찾지 못했습니다."));
		}
		// 기존 작업의 키나 같은 세대의 다른 작업으로 처리해도 이 요청 ID로 결과를 기록한다.
		var result = loadLocationRevocationPort.findByKey(memberId, requestId)
			.map(job -> replayOperatorJob(job, expectedRevision))
			.orElseGet(() -> {
				if (expectedRevision == null && familyLocation.get().accountBased()) {
					throw InvalidOperatorRevocationException.confirmedTargetRequired();
				}
				long revision = expectedRevision == null ? member.getLocationConsentRevision() : expectedRevision;
				return acceptWithoutKey(new RevokeAllLocationConsentCommand(memberId, requestId, revision), member);
			});
		if (result.outcome() == RevokeAllLocationConsentResult.Outcome.ACCEPTED) {
			revocationRequests.save(new LocationRevocationRequest(requestId, memberId,
					LocationRevocationRequest.Outcome.ACCEPTED, result.revocationId(), operatorId, clock.instant(),
					LocationRevocationRequest.Source.OPERATOR_MAIL));
		}
		return result;
	}

	private static RevokeAllLocationConsentResult replayOperatorJob(LocationRevocationJob job, Long expectedRevision) {
		if (expectedRevision != null && job.expectedRevision() != expectedRevision) {
			throw new LocationRevocationKeyConflictException();
		}
		return accepted(job);
	}

	private RevokeAllLocationConsentResult acceptWithoutKey(RevokeAllLocationConsentCommand command, Member member) {
		// 회원이 확인한 세대가 아니면 아무것도 바꾸지 않는다. 다른 기기의 새 동의를 지우지 않는다
		if (member.getLocationConsentRevision() != command.expectedRevision()) {
			return RevokeAllLocationConsentResult.stale();
		}
		// 다른 기기가 같은 세대를 이미 철회했으면 그 작업을 돌려준다. 세대 하나에 작업은 하나다
		Optional<LocationRevocationJob> sameRevision =
				loadLocationRevocationPort.findByRevision(member.getId(), command.expectedRevision());
		if (sameRevision.isPresent()) {
			return accepted(sameRevision.get());
		}
		Instant now = Instant.now(clock);
		member.revokeLocationConsent(now);
		saveMemberPort.save(member);
		deleteLocationUsagePort.deleteOf(member.getId());
		// 그 회원이 올린 다이어리 사진 id의 최댓값을 상한으로 둔다. 재동의 뒤 올린 사진은 이보다 커서 이 작업이 지우지 않고,
		// 같은 키 재시도와 같은 세대 철회는 위에서 원래 작업을 돌려주므로 상한이 바뀌지 않는다 (#775).
		// 사진 업로드는 아직 회원 위치 게이트를 거치지 않아, 수락 전에 동의를 읽은 업로드가 상한보다 큰 id로 늦게 저장될 수 있다.
		// 이 쓰기 직렬화는 #776에서 업로드를 게이트 안 세대 재검사로 옮길 때 연결한다
		long mediaUpperAssetId = loadMediaUpperAssetIdPort.upperAssetId(member.getId());
		LocationRevocationJob job = saveLocationRevocationPort.create(member.getId(), command.idempotencyKey(),
				command.expectedRevision(), mediaUpperAssetId, now);
		return accepted(job);
	}

	// 잠그고 읽어 그 사이 커밋된 탈퇴를 덮지 않는다. 탈퇴했으면 저장하지 않는다 (LocationConsentService와 같음)
	private Member loadActive(Long memberId) {
		Member member = loadMemberPort.loadForConsent(memberId).orElseThrow(MemberNotFoundException::new);
		if (member.isWithdrawn()) {
			throw new MemberNotFoundException();
		}
		return member;
	}

	private static RevokeAllLocationConsentResult accepted(LocationRevocationJob job) {
		return RevokeAllLocationConsentResult.accepted(job.id(), job.status());
	}
}
