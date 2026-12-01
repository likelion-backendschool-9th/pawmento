package com.pawmento.member.adapter.out.persistence;

import org.springframework.stereotype.Repository;

import com.pawmento.member.application.port.out.SerializeWithdrawalsPort;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Repository
public class WithdrawalSerialAdapter implements SerializeWithdrawalsPort {

	// 탈퇴 전용 열쇠 번호. 다른 기능이 advisory lock을 쓰게 되면 겹치지 않는 번호를 고른다
	static final long WITHDRAWAL_LOCK_KEY = 155_001L;

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	public void waitForTurn() {
		entityManager.createNamedQuery("select pg_advisory_xact_lock(:key)")
				.setParameter("key", WITHDRAWAL_LOCK_KEY)
				.getSingleResult();
	}
}
