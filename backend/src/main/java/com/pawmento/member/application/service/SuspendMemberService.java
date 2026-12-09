package com.pawmento.member.application.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.MemberSuspensionDisabledException;
import com.pawmento.member.application.port.in.MemberSuspensionResult;
import com.pawmento.member.application.port.in.SuspendMemberCommand;
import com.pawmento.member.application.port.in.SuspendMemberResult;
import com.pawmento.member.application.port.in.SuspendMemberUseCase;
import com.pawmento.member.application.port.out.CheckMemberSuspensionSwitchPort;
import com.pawmento.member.domain.MemberSuspension;

import lombok.RequiredArgsConstructor;

// 정지를 커밋한 뒤 안내 메일을 보낸다. 메일을 보내지 못해도 정지는 그대로다 (#1017-R1·R7).
// 트랜잭션을 열지 않는다. 메일을 정지 저장과 같은 트랜잭션에서 보내면 정지가 커밋되기 전에 메일이 나갈 수 있다
@Service
@RequiredArgsConstructor
public class SuspendMemberService implements SuspendMemberUseCase {

	private static final Logger log = LoggerFactory.getLogger(SuspendMemberService.class);

	private final MemberSuspensionWriter writer;

	private final SuspensionNoticeSender notices;

	private final CheckMemberSuspensionSwitchPort suspensionSwitch;

	@Override
	public SuspendMemberResult suspend(SuspendMemberCommand command) {
		if (!suspensionSwitch.enabled()) {
			throw new MemberSuspensionDisabledException();
		}
		MemberSuspension saved = writer.suspend(command);
		log.info("관리자 {}가 회원 {}을 정지했습니다. 정지 {}, 끝나는 시각 {}", command.suspendedBy(), saved.memberId(),
				saved.id(), saved.endsAt());
		SuspensionNoticeSender.Attempt notice = notices.deliver(saved.memberId(), saved.id(), false);
		if (notice.noticeSentAt() == null) {
			log.warn("회원 {}의 정지 {} 안내 메일을 보내지 못했습니다. 결과 {}", saved.memberId(), saved.id(), notice.status());
		}
		return new SuspendMemberResult(MemberSuspensionResult.from(
				notice.noticeSentAt() == null ? saved : saved.noticeSent(notice.noticeSentAt())),
				notice.noticeSentAt() != null);
	}
}
