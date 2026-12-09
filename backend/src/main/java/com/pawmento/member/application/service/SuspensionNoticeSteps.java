package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MemberSuspensionPort;
import com.pawmento.member.application.port.out.SendSuspensionMailPort;
import com.pawmento.member.application.port.out.SendSuspensionMailPort.Outcome;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberSuspension;
import com.pawmento.member.domain.MemberSuspension.NoticeState;

import lombok.RequiredArgsConstructor;

// 정지 안내 메일 발송 절차의 두 트랜잭션 (#1017-R7, PR #1040 리뷰). SuspensionNoticeSender가 차례로 부른다.
// 시각은 정지 행 잠금을 얻은 뒤에 읽는다. 잠금을 기다리는 사이 정지가 끝났으면 끝난 것으로 본다
@Component
@RequiredArgsConstructor
class SuspensionNoticeSteps {

	enum Status {
		CLAIMED, SENT, FAILED, ALREADY_SENT, NOT_CURRENT, IN_DOUBT
	}

	record Step(Status status, Instant at) {
	}

	private final MemberSuspensionPort suspensions;

	private final LoadMemberPort loadMemberPort;

	private final SendSuspensionMailPort mail;

	private final Clock clock;

	// 1. 정지 행을 잠그고 보낼 수 있는지 본 뒤 시도 시각을 남기고 커밋한다. 이 시각이 커밋돼 있어서, 메일을 보낸 뒤 결과를
	// 남기지 못해도 '결과를 모름'으로 남는다. 결과를 모르는 정지는 resendInDoubt일 때만 다시 시도한다
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Step claim(Long memberId, Long suspensionId, boolean resendInDoubt) {
		MemberSuspension suspension = suspensions.lock(suspensionId).orElse(null);
		Instant now = Instant.now(clock);
		if (suspension == null || !suspension.memberId().equals(memberId) || !suspension.isActiveAt(now)) {
			return new Step(Status.NOT_CURRENT, null);
		}
		NoticeState state = suspension.noticeState();
		if (state == NoticeState.SENT) {
			return new Step(Status.ALREADY_SENT, suspension.noticeSentAt());
		}
		if (state == NoticeState.IN_DOUBT && !resendInDoubt) {
			return new Step(Status.IN_DOUBT, null);
		}
		MemberSuspension claimed = suspension.noticeAttempted(now);
		suspensions.update(claimed);
		return new Step(Status.CLAIMED, claimed.noticeAttemptedAt());
	}

	// 2. 정지 행을 다시 잠그고 메일을 보낸 뒤 결과 시각을 남긴다. 메일 서버가 받았는지 모르면 남기지 않는다. 메일 서버를 기다리는 동안 잠금을 쥐고 있어서,
	// 그 사이 누른 다시 보내기는 1에서 기다렸다가 이 결과를 본다. 그 사이 다른 시도가 시도 시각을 바꿨으면 보내지 않는다
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Step send(Long memberId, Long suspensionId, Instant attemptedAt) {
		MemberSuspension suspension = suspensions.lock(suspensionId).orElse(null);
		Instant now = Instant.now(clock);
		if (suspension == null || !suspension.isActiveAt(now)) {
			return new Step(Status.NOT_CURRENT, null);
		}
		if (suspension.noticeSentAt() != null) {
			return new Step(Status.ALREADY_SENT, suspension.noticeSentAt());
		}
		if (!attemptedAt.equals(suspension.noticeAttemptedAt())) {
			return new Step(Status.IN_DOUBT, null);
		}
		String email = loadMemberPort.loadById(memberId).map(Member::getEmail).orElse(null);
		Outcome outcome = email == null ? Outcome.REJECTED : mail.send(email, suspension.endsAt(), suspension.reason());
		Instant at = Instant.now(clock);
		return switch (outcome) {
			case SENT -> {
				MemberSuspension updated = suspension.noticeSent(at);
				suspensions.update(updated);
				yield new Step(Status.SENT, updated.noticeSentAt());
			}
			case REJECTED -> {
				suspensions.update(suspension.noticeFailed(at));
				yield new Step(Status.FAILED, null);
			}
			// 메일 서버가 받았는지 모르면 결과 시각을 남기지 않는다. 시도 시각만 남아 '결과를 모름'이다 (PR #1040 리뷰)
			case UNKNOWN -> new Step(Status.IN_DOUBT, null);
		};
	}
}
