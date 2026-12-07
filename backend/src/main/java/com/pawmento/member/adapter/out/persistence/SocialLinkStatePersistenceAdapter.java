package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.ConsumeSocialLinkStatePort;
import com.pawmento.member.application.port.out.SaveSocialLinkStatePort;
import com.pawmento.member.application.port.out.SocialLinkState;
import com.pawmento.member.domain.AuthProvider;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class SocialLinkStatePersistenceAdapter implements SaveSocialLinkStatePort, ConsumeSocialLinkStatePort {

	private final SocialLinkStateJpaRepository jpaRepository;

	// 이전 행 지우기와 새 행 넣기를 한 트랜잭션으로 한다
	@Override
	@Transactional
	public void replace(String previousBrowserHash, SocialLinkState state, Instant now) {
		if (previousBrowserHash != null) {
			jpaRepository.deleteByBrowser(previousBrowserHash);
		}
		jpaRepository.deleteExpired(now);
		jpaRepository.save(SocialLinkStateJpaEntity.from(state));
	}

	// 제공자를 부르기 전에 커밋되도록 자기 트랜잭션에서 지운다 (#109-S20)
	@Override
	@Transactional
	public boolean consume(String stateHash, String browserHash, Long memberId, AuthProvider provider, Instant now) {
		return jpaRepository.consume(stateHash, browserHash, memberId, provider, now) == 1;
	}
}
