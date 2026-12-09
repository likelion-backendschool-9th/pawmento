package com.pawmento.member.application.service;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

// 정지 안내 메일 발송 절차 (#1017-R7). 처음 보내기와 다시 보내기가 함께 쓴다.
// 시도 시각을 먼저 커밋하고(claim), 정지 행을 잠근 채 메일을 보내고 결과를 남긴다(send).
// 처음 발송이 메일 서버를 기다리는 동안 누른 다시 보내기는 잠금을 기다렸다가 결과를 보므로 메일은 한 통이다.
// send가 실패하면(메일은 갔는데 결과 저장이 실패했을 수 있음) 시도 시각만 남아 '결과를 모름'이 된다 (PR #1040 리뷰).
// claim이 실패하면 메일을 보내지 않고 FAILED다. 시도 시각이 남지 않았으므로 다시 보내기는 확인 없이 보낸다 (PR #1040 리뷰).
// 이 정지 행만 잠그므로 쓰기 확인(잠그지 않고 읽음)과 다른 회원의 정지는 기다리지 않는다
@Component
@RequiredArgsConstructor
class SuspensionNoticeSender {

	private static final Logger log = LoggerFactory.getLogger(SuspensionNoticeSender.class);

	enum Status {
		SENT, FAILED, ALREADY_SENT, NOT_CURRENT, IN_DOUBT
	}

	record Attempt(Status status, Instant noticeSentAt) {
	}

	private final SuspensionNoticeSteps steps;

	Attempt deliver(Long memberId, Long suspensionId, boolean resendInDoubt) {
		SuspensionNoticeSteps.Step claim;
		try {
			claim = steps.claim(memberId, suspensionId, resendInDoubt);
		}
		catch (RuntimeException e) {
			// 시도를 남기지 못했으면 메일을 보내지 않고 보내지 못한 것으로 돌려준다. 정지는 이미 커밋돼 있어 500으로 끝내면
			// 관리자가 정지가 실패한 줄 알고 다시 누르게 된다 (PR #1040 리뷰)
			log.warn("회원 {}의 정지 {} 안내 메일 시도를 남기지 못해 보내지 않았습니다: {}", memberId, suspensionId,
					e.getClass().getSimpleName());
			return new Attempt(Status.FAILED, null);
		}
		if (claim.status() != SuspensionNoticeSteps.Status.CLAIMED) {
			return attempt(claim);
		}
		try {
			return attempt(steps.send(memberId, suspensionId, claim.at()));
		}
		catch (RuntimeException e) {
			log.warn("회원 {}의 정지 {} 안내 메일 결과를 남기지 못했습니다. 메일이 갔는지 알 수 없습니다: {}", memberId, suspensionId,
					e.getClass().getSimpleName());
			return new Attempt(Status.IN_DOUBT, null);
		}
	}

	private static Attempt attempt(SuspensionNoticeSteps.Step step) {
		Status status = switch (step.status()) {
			case SENT -> Status.SENT;
			case FAILED -> Status.FAILED;
			case ALREADY_SENT -> Status.ALREADY_SENT;
			case NOT_CURRENT -> Status.NOT_CURRENT;
			case IN_DOUBT, CLAIMED -> Status.IN_DOUBT;
		};
		return new Attempt(status, status == Status.SENT || status == Status.ALREADY_SENT ? step.at() : null);
	}
}
