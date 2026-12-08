package com.pawmento.community.application.port.in;

public record ListReactedPostsQuery(Long memberId, Reaction reaction, int size, Long cursor) {

	public enum Reaction {
		LIKE, BOOKMARK
	}

}
