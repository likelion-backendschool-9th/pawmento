package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.MemberSuspensionPort;
import com.pawmento.member.domain.MemberSuspension;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class MemberSuspensionPersistenceAdapter implements MemberSuspensionPort {

	private final MemberSuspensionJpaRepository jpaRepository;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public MemberSuspension save(MemberSuspension suspension) {
		return jpaRepository.saveAndFlush(MemberSuspensionJpaEntity.from(suspension)).toDomain();
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void update(MemberSuspension suspension) {
		MemberSuspensionJpaEntity entity = jpaRepository.findById(suspension.id()).orElseThrow();
		entity.apply(suspension);
		jpaRepository.flush();
	}

	@Override
	public Optional<MemberSuspension> findActive(Long memberId, Instant now) {
		return jpaRepository.findActive(memberId, now, Limit.of(1)).stream().findFirst()
			.map(MemberSuspensionJpaEntity::toDomain);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<MemberSuspension> lock(Long suspensionId) {
		return jpaRepository.findForUpdate(suspensionId).map(MemberSuspensionJpaEntity::toDomain);
	}

	@Override
	public List<MemberSuspension> findRecent(Long memberId, int limit) {
		return jpaRepository.findByMemberIdOrderByIdDesc(memberId, Limit.of(limit)).stream()
			.map(MemberSuspensionJpaEntity::toDomain)
			.toList();
	}
}
