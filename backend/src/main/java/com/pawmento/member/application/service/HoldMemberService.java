package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.HoldMemberCommand;
import com.pawmento.member.application.port.in.HoldMemberUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;

import lombok.RequiredArgsConstructor;

// 하드 삭제는 회원 행을 배타 잠금으로 먼저 잡는다. 공유 잠금을 쥔 트랜잭션이 커밋할 때까지 하드 삭제가 기다리고,
// 하드 삭제가 먼저면 이쪽이 그 커밋을 기다린다 (#583)
@Service
@RequiredArgsConstructor
public class HoldMemberService implements HoldMemberUseCase {

	private final LoadMemberPort loadMemberPort;

	// 잠금은 부르는 쪽 트랜잭션이 끝날 때 풀리므로 그 안에서만 부를 수 있다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void hold(HoldMemberCommand command) {
		loadMemberPort.loadForShare(command.memberId());
	}
}
