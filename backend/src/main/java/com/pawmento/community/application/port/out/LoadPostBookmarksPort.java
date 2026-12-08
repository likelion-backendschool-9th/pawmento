package com.pawmento.community.application.port.out;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.pawmento.community.domain.PostBookmarkState;

public interface LoadPostBookmarksPort {

	// 북마크가 없는 글은 맵에서 빠지고, 빈 입력에는 빈 맵을 돌려준다
	Map<Long, PostBookmarkState> loadByPostIds(Collection<Long> postIds, Long memberId);

	default PostBookmarkState load(Long postId, Long memberId) {
		return loadByPostIds(List.of(postId), memberId).getOrDefault(postId, PostBookmarkState.EMPTY);
	}

}
