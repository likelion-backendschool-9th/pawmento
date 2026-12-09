package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.exception.MemberSuspensionChangedException;
import com.pawmento.member.application.port.in.LiftMemberSuspensionCommand;
import com.pawmento.member.application.port.in.LiftMemberSuspensionUseCase;
import com.pawmento.member.application.port.in.MemberSuspensionResult;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MemberSuspensionPort;
import com.pawmento.member.domain.MemberSuspension;

import lombok.RequiredArgsConstructor;

// 정지 행을 잠그고 그 회원의 지금 정지일 때만 해제한다. 두 관리자가 같은 정지를 해제하면 늦은 쪽은 충돌이다 (#1017-R2, S5).
// 해제할 때는 메일을 보내지 않는다 (#1017-R7)
@Service
@RequiredArgsConstructor
public class LiftMemberSuspensionService implements LiftMemberSuspensionUseCase {

	private static final Logger log = LoggerFactory.getLogger(LiftMemberSuspensionService.class);

	private final LoadMemberPort loadMemberPort;

	private final MemberSuspensionPort suspensions;

	private final Clock clock;

	@Override
	@Transactional
	public MemberSuspensionResult lift(LiftMemberSuspensionCommand command) {
		Instant now = Instant.now(clock);
		MemberSuspensionTargets.visible(loadMemberPort.loadById(command.memberId()), now)
			.orElseThrow(MemberNotFoundException::new);
		MemberSuspension current = suspensions.lock(command.suspensionId())
			.filter(found -> found.memberId().equals(command.memberId()) && found.isActiveAt(now))
			.orElseThrow(MemberSuspensionChangedException::new);
		MemberSuspension lifted = current.lift(command.liftedBy(), command.reason(), now);
		suspensions.update(lifted);
		log.info("관리자 {}가 회원 {}의 정지 {}를 해제했습니다.", command.liftedBy(), command.memberId(), current.id());
		return MemberSuspensionResult.from(lifted);
	}
}
