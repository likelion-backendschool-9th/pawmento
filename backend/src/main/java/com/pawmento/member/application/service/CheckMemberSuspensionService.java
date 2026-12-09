package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberSuspendedException;
import com.pawmento.member.application.port.in.ActiveMemberSuspension;
import com.pawmento.member.application.port.in.CheckMemberSuspensionUseCase;
import com.pawmento.member.application.port.out.MemberSuspensionPort;

import lombok.RequiredArgsConstructor;

// 요청을 처리할 때마다 다시 읽는다. 끝나는 시각이 지났거나 해제된 정지는 없는 것으로 본다 (#1017-R3)
@Service
@RequiredArgsConstructor
public class CheckMemberSuspensionService implements CheckMemberSuspensionUseCase {

	private final MemberSuspensionPort suspensions;

	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public Optional<ActiveMemberSuspension> findActive(Long memberId) {
		return suspensions.findActive(memberId, Instant.now(clock))
			.map(suspension -> new ActiveMemberSuspension(suspension.endsAt(), suspension.reason()));
	}

	@Override
	@Transactional(readOnly = true)
	public void requireNotSuspended(Long memberId) {
		findActive(memberId).ifPresent(active -> {
			throw new MemberSuspendedException(active.endsAt(), active.reason());
		});
	}
}
