package com.pawmento.member.application.service;

import java.util.function.Supplier;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.pawmento.member.application.port.in.MemberLocationGateUseCase;
import com.pawmento.member.application.port.out.MemberLocationLockPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MemberLocationGateService implements MemberLocationGateUseCase {

	private final MemberLocationLockPort memberLocationLockPort;

	// 게이트는 트랜잭션 밖에서 먼저 잡는다. 행 잠금을 쥔 채 게이트를 기다리면 철회와 서로 기다릴 수 있다 (#597 경합 8)
	@Override
	public <T> T execute(Long memberId, Supplier<T> action) {
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("회원 위치 게이트는 트랜잭션 밖에서 잡아야 합니다.");
		}
		return memberLocationLockPort.withLock(memberId, action);
	}
}
