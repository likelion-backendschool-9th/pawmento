package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.exception.MemberSuspensionChangedException;
import com.pawmento.member.application.exception.SuspensionNoticeAlreadySentException;
import com.pawmento.member.application.exception.SuspensionNoticeInDoubtException;
import com.pawmento.member.application.port.in.ResendSuspensionNoticeCommand;
import com.pawmento.member.application.port.in.ResendSuspensionNoticeUseCase;
import com.pawmento.member.application.port.in.SuspensionNoticeResult;
import com.pawmento.member.application.port.out.LoadMemberPort;

import lombok.RequiredArgsConstructor;

// 관리자 화면은 회원 이메일을 보여 주지 않으므로 주소를 꺼내지 않고 member가 가입 이메일로 다시 보낸다 (#1017-R7).
// 처음 발송과 같은 절차라 두 관리자가 함께 눌러도, 처음 발송 중에 눌러도 메일은 한 통이다
@Service
@RequiredArgsConstructor
public class ResendSuspensionNoticeService implements ResendSuspensionNoticeUseCase {

	private final LoadMemberPort loadMemberPort;

	private final SuspensionNoticeSender notices;

	private final Clock clock;

	@Override
	public SuspensionNoticeResult resend(ResendSuspensionNoticeCommand command) {
		MemberSuspensionTargets.visible(loadMemberPort.loadById(command.memberId()), Instant.now(clock))
			.orElseThrow(MemberNotFoundException::new);
		SuspensionNoticeSender.Attempt attempt = notices.deliver(command.memberId(), command.suspensionId(),
				command.resendInDoubt());
		return switch (attempt.status()) {
			case NOT_CURRENT -> throw new MemberSuspensionChangedException();
			case ALREADY_SENT -> throw new SuspensionNoticeAlreadySentException();
			case IN_DOUBT -> throw new SuspensionNoticeInDoubtException();
			case SENT, FAILED -> new SuspensionNoticeResult(attempt.noticeSentAt() != null, attempt.noticeSentAt());
		};
	}
}
