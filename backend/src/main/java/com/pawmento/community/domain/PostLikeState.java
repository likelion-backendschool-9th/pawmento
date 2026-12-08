package com.pawmento.community.domain;

public record PostLikeState(long likeCount, boolean liked) {

	public static final PostLikeState EMPTY = new PostLikeState(0L, false);

}
