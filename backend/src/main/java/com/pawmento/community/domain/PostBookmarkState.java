package com.pawmento.community.domain;

public record PostBookmarkState(long bookmarkCount, boolean bookmarked) {

	public static final PostBookmarkState EMPTY = new PostBookmarkState(0L, false);

}
