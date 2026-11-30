package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.WithdrawMemberCommand;
import com.pawmento.member.application.port.in.WithdrawMemberUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 회원을 탈퇴 대기로 바꾼다. 행은 지우지 않고 30일 보관한다 (#155-S1)
@Service
@RequiredArgsConstructor
public class WithdrawMemberService implements WithdrawMemberUseCase {
	private final LoadMemberPort loadMemberPort;
	private final SaveMemberPort saveMemberPort;
	private final Clock clock;

	@Override
	@Transactional
	public void withdraw(WithdrawMemberCommand command) {
		Member member = loadMemberPort.loadById(command.memberId()).orElseThrow(MemberNotFoundException::new);
		member.withdraw(Instant.now(clock));
		saveMemberPort.save(member);
	}
}