package com.pawmento.member.application.port.out;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.pawmento.member.domain.FeedProfile;

// 피드 프로필 저장소 (#1096). 없으면 빈 프로필로 본다
public interface FeedProfilePort {

	Optional<FeedProfile> load(Long memberId);

	List<FeedProfile> loadVisibleAvatars(Collection<Long> memberIds);

	void save(FeedProfile profile);

	void delete(Long memberId);

	// 이 사진을 프로필·커버로 쓰는 줄 수. media의 참조 수 보정이 쓴다
	long countByAssetId(Long assetId);
}
