package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.pawmento.member.application.port.out.DeleteRestoreTokenPort;
import com.pawmento.member.application.port.out.LoadRestoreTokenPort;
import com.pawmento.member.application.port.out.RestoreTicket;
import com.pawmento.member.application.port.out.SaveRestoreTokenPort;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class MemberRestoreTokenPersistenceAdapter implements SaveRestoreTokenPort, LoadRestoreTokenPort, DeleteRestoreTokenPort {

	private final MemberRestoreTokenJpaRepository jpaRepository;

	@Override
	public void save(Long memberId, String tokenHash, int authVersion, Instant expiresAt, Instant now) {
		jpaRepository.save(MemberRestoreTokenJpaEntity.issue(memberId, tokenHash, authVersion, expiresAt, now));
	}

	@Override
	public Optional<RestoreTicket> loadUsable(String tokenHash, Instant now) {
		return jpaRepository.findByTokenHash(tokenHash)
				.filter(token -> now.isBefore(token.getExpiresAt()))
				.map(token -> new RestoreTicket(token.getId(), token.getMemberId(), token.getAuthVersion()));
	}

	@Override
	public boolean spend(Long tokenId) {
		return jpaRepository.deleteOne(tokenId) == 1;
	}

	@Override
	public void deleteAllOf(Long memberId) {
		jpaRepository.deleteAllByMember(memberId);
	}
}
