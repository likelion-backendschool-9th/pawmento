package com.pawmento.community.application.port.in;

public interface PostLikeUseCase {

	Result like(Long memberId, Long postId);

	Result unlike(Long memberId, Long postId);

	record Result(boolean liked, long likeCount) {
	}

}
