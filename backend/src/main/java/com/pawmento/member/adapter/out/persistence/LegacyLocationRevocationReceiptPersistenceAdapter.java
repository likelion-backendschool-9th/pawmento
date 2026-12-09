package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.SaveLegacyLocationRevocationReceiptPort;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@Repository
class LegacyLocationRevocationReceiptPersistenceAdapter implements SaveLegacyLocationRevocationReceiptPort {

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void insertUnmatched(UUID receiptId, Long memberId, Instant receivedAt) {
		entityManager.persist(new LegacyLocationRevocationReceiptJpaEntity(receiptId, memberId, receivedAt));
	}
}
