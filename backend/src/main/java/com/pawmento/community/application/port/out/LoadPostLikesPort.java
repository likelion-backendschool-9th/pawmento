package com.pawmento.community.application.port.out;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.pawmento.community.domain.PostLikeState;

public interface LoadPostLikesPort {

	// 좋아요가 없는 글은 맵에서 빠지고, 빈 입력에는 빈 맵을 돌려준다
	Map<Long, PostLikeState> loadByPostIds(Collection<Long> postIds, Long memberId);

	default PostLikeState load(Long postId, Long memberId) {
		return loadByPostIds(List.of(postId), memberId).getOrDefault(postId, PostLikeState.EMPTY);
	}

}
