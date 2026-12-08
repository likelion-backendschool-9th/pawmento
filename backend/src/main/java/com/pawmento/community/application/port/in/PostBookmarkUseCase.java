package com.pawmento.community.application.port.in;

public interface PostBookmarkUseCase {

	Result bookmark(Long memberId, Long postId);

	Result unbookmark(Long memberId, Long postId);

	record Result(boolean bookmarked, long bookmarkCount) {
	}

}
