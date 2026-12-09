package com.pawmento.member.adapter.out.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.pawmento.member.application.port.out.FeedProfilePort;
import com.pawmento.member.domain.FeedProfile;
import com.pawmento.member.domain.MemberStatus;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class FeedProfilePersistenceAdapter implements FeedProfilePort {

	private final FeedProfileJpaRepository repository;

	@Override
	public Optional<FeedProfile> load(Long memberId) {
		return repository.findById(memberId).map(FeedProfileJpaEntity::toDomain);
	}

	@Override
	public List<FeedProfile> loadVisibleAvatars(Collection<Long> memberIds) {
		return repository.findVisibleAvatars(memberIds, MemberStatus.WITHDRAWN)
				.stream().map(FeedProfileJpaEntity::toDomain).toList();
	}

	// 회원 id가 키라 있으면 고치고 없으면 새로 넣는다
	@Override
	public void save(FeedProfile profile) {
		repository.saveAndFlush(FeedProfileJpaEntity.from(profile));
	}

	@Override
	public void delete(Long memberId) {
		repository.deleteById(memberId);
	}

	@Override
	public long countByAssetId(Long assetId) {
		return repository.countByAssetId(assetId);
	}
}
