package com.pawmento.community.application.port.out;

import java.util.List;

import com.pawmento.community.domain.Post;

public interface LoadReactedPostsPort {

	// 공개 글만 반응 행 id 내림차순으로 돌려준다. 커서가 있으면 그보다 작은 id를 고른다.
	List<ReactedPost> findLikedPage(Long memberId, Long cursor, int limit);

	List<ReactedPost> findBookmarkedPage(Long memberId, Long cursor, int limit);

	record ReactedPost(Post post, Long reactionId) {
	}

}
