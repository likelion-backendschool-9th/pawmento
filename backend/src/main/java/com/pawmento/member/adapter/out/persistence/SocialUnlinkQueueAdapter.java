package com.pawmento.member.adapter.out.persistence;

import java.util.List;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.PendingUnlink;
import com.pawmento.member.application.port.out.SocialUnlinkQueuePort;

import lombok.RequiredArgsConstructor;

// 연결 끊기 대기열. 서비스는 트랜잭션 없이 부르고, 메서드마다 짧은 트랜잭션으로 바로 커밋한다 (#155-S16)
@Repository
@RequiredArgsConstructor
class SocialUnlinkQueueAdapter implements SocialUnlinkQueuePort {

	private final SocialUnlinkRetryJpaRepository repository;

	@Override
	@Transactional(readOnly = true)
	public List<PendingUnlink> loadPending() {
		return repository.findAllByOrderByIdAsc().stream()
			.map(entity -> new PendingUnlink(entity.getId(), entity.getProvider(), entity.getProviderUserId(),
					entity.getEncryptedToken(), entity.getAttempts()))
			.toList();
	}

	@Override
	@Transactional
	public void remove(Long id) {
		repository.deleteById(id);
	}

	@Override
	@Transactional
	public void recordFailure(Long id) {
		repository.increaseAttempts(id);
	}
}
