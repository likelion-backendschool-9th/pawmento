package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MemberSuspensionPort;
import com.pawmento.member.application.port.out.SendSuspensionMailPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberSuspension;

import lombok.RequiredArgsConstructor;

// 정지 안내 메일 발송 절차 (#1017-R7). 처음 보내기와 다시 보내기가 함께 쓴다.
// 새 트랜잭션에서 정지 행을 잠그고, 지금 정지이고 아직 보내지 않았을 때만 보낸 뒤 결과 시각을 남기고 커밋한다.
// 처음 발송이 메일 서버를 기다리는 동안 다시 보내기는 잠금을 기다렸다가 결과를 보므로 메일은 한 통이다.
// 이 정지 행만 잠그므로 쓰기 확인(잠그지 않고 읽음)과 다른 회원의 정지는 기다리지 않는다
@Component
@RequiredArgsConstructor
class SuspensionNoticeSender {

	enum Status {
		SENT, FAILED, ALREADY_SENT, NOT_CURRENT
	}

	record Attempt(Status status, Instant noticeSentAt) {
	}

	private final MemberSuspensionPort suspensions;

	private final LoadMemberPort loadMemberPort;

	private final SendSuspensionMailPort mail;

	private final Clock clock;

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public Attempt deliver(Long memberId, Long suspensionId) {
		MemberSuspension suspension = suspensions.lock(suspensionId)
			.filter(found -> found.memberId().equals(memberId) && found.isActiveAt(Instant.now(clock)))
			.orElse(null);
		if (suspension == null) {
			return new Attempt(Status.NOT_CURRENT, null);
		}
		if (suspension.noticeSentAt() != null) {
			return new Attempt(Status.ALREADY_SENT, suspension.noticeSentAt());
		}
		String email = loadMemberPort.loadById(memberId).map(Member::getEmail).orElse(null);
		boolean sent = email != null && mail.send(email, suspension.endsAt(), suspension.reason());
		Instant at = Instant.now(clock);
		if (sent) {
			MemberSuspension updated = suspension.noticeSent(at);
			suspensions.update(updated);
			return new Attempt(Status.SENT, updated.noticeSentAt());
		}
		suspensions.update(suspension.noticeFailed(at));
		return new Attempt(Status.FAILED, null);
	}
}
