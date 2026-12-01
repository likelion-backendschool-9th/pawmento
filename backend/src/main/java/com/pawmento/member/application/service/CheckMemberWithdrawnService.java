package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.CheckMemberWithdrawnUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CheckMemberWithdrawnService implements CheckMemberWithdrawnUseCase {
	private final LoadMemberPort loadMemberPort;

	// 부른 쪽 트랜잭션 안에서만 쓴다. 그래야 잠금이 그 트랜잭션 끝까지 유지된다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean lockAndCheckWithdrawn(Long memberId) {
		// 회원 행이 없으면 막을 탈퇴도 없다
		return loadMemberPort.loadForShare(memberId).map(Member::isWithdrawn).orElse(false);
	}
}
