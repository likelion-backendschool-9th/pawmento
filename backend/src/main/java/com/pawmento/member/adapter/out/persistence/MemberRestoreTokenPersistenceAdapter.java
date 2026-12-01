package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import org.springframework.stereotype.Repository;

import com.pawmento.member.application.port.out.SaveRestoreTokenPort;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class MemberRestoreTokenPersistenceAdapter implements SaveRestoreTokenPort {

	private final MemberRestoreTokenJpaRepository jpaRepository;

	@Override
	public void save(Long memberId, String tokenHash, int authVersion, Instant expiresAt, Instant now) {
		jpaRepository.save(MemberRestoreTokenJpaEntity.issue(memberId, tokenHash, authVersion, expiresAt, now));
	}
}