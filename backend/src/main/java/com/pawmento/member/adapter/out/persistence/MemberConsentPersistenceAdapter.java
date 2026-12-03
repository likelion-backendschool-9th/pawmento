package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.RecordConsentPort;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class MemberConsentPersistenceAdapter implements RecordConsentPort {

	private final MemberConsentJpaRepository jpaRepository;

	// 항목마다 한 줄. 버전은 지금 정책에서 가져와, 나중에 어느 판에 동의했는지 알 수 있게 한다
	@Override
	public void record(Long memberId, Set<ConsentItem> agreed, Instant agreedAt) {
		jpaRepository.saveAll(agreed.stream()
			.map(item -> new MemberConsentJpaEntity(memberId, item, ConsentPolicy.itemVersion(item), agreedAt))
			.toList());
	}

}
