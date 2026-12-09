package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.AdminNotSuspendableException;
import com.pawmento.member.application.exception.MemberAlreadySuspendedException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.SuspendMemberCommand;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MemberSuspensionPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.member.domain.MemberSuspension;

import lombok.RequiredArgsConstructor;

// 정지 저장 트랜잭션 (#1017-R1). 회원 행을 잠근 뒤 지금 정지를 확인하므로, 같은 회원에 두 요청이 함께 와도 정지는 하나다.
// 안내 메일은 이 트랜잭션을 커밋한 뒤 SuspensionNoticeSender가 보낸다
@Component
@RequiredArgsConstructor
class MemberSuspensionWriter {

	private final LoadMemberPort loadMemberPort;

	private final MemberSuspensionPort suspensions;

	private final Clock clock;

	@Transactional
	public MemberSuspension suspend(SuspendMemberCommand command) {
		Instant now = Instant.now(clock);
		Member member = MemberSuspensionTargets.visible(loadMemberPort.loadForSuspension(command.memberId()), now)
			.orElseThrow(MemberNotFoundException::new);
		if (member.getRole() == MemberRole.ADMIN) {
			throw new AdminNotSuspendableException();
		}
		if (suspensions.findActive(member.getId(), now).isPresent()) {
			throw new MemberAlreadySuspendedException();
		}
		return suspensions.save(
				MemberSuspension.start(member.getId(), command.days(), command.reason(), command.suspendedBy(), now));
	}
}
