package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.SaveSocialLinkStatePort;
import com.pawmento.member.application.port.out.SocialLinkState;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class SocialLinkStatePersistenceAdapter implements SaveSocialLinkStatePort {

	private final SocialLinkStateJpaRepository jpaRepository;

	// 이전 행 지우기와 새 행 넣기를 한 트랜잭션으로 한다
	@Override
	@Transactional
	public void replace(String previousBrowserHash, SocialLinkState state, Instant now) {
		if (previousBrowserHash != null) {
			jpaRepository.deleteByBrowser(previousBrowserHash);
		}
		jpaRepository.deleteExpired(state.memberId(), now);
		jpaRepository.save(SocialLinkStateJpaEntity.from(state));
	}
}
