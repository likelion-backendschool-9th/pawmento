package com.pawmento.member.adapter.out.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.LocationRevocationRequest;
import com.pawmento.member.application.port.out.LocationRevocationRequestPort;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class LocationRevocationRequestPersistenceAdapter implements LocationRevocationRequestPort {

	private final LocationRevocationRequestJpaRepository jpaRepository;

	@PersistenceContext
	private EntityManager entityManager;

	@Override
	public Optional<LocationRevocationRequest> find(UUID requestId) {
		return jpaRepository.findById(requestId).map(LocationRevocationRequestJpaEntity::toRequest);
	}

	// 회원 행을 잠근 판정 트랜잭션 안에서만 남긴다. ID를 정해 넣으므로 save(merge) 대신 persist로 넣어, 같은 요청 ID가 있으면 덮지 않고 실패한다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void save(LocationRevocationRequest request) {
		entityManager.persist(LocationRevocationRequestJpaEntity.from(request));
		entityManager.flush();
	}
}
