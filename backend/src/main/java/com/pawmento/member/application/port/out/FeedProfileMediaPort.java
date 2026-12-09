package com.pawmento.member.application.port.out;

import java.util.List;

import com.pawmento.member.application.port.in.GetFeedProfilePhotoUseCase.Photo;

// 피드 프로필 사진의 media 참조 (#1096). 커뮤니티의 PostMediaPort와 같은 순서로 쓴다:
// 프로필을 저장하기 전에 lockReferences, 저장한 뒤 changeReferences
public interface FeedProfileMediaPort {

	void lockReferences(Long memberId, List<Long> previous, List<Long> requested);

	void changeReferences(Long memberId, List<Long> previous, List<Long> requested);

	// media가 내줄 수 없는 상태(지우는 중 등)면 FeedProfilePhotoNotFoundException이다
	Photo getFile(Long assetId, boolean thumbnail);
}
