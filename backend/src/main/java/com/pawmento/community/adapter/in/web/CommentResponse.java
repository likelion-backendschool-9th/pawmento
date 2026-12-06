package com.pawmento.community.adapter.in.web;

import java.time.Instant;

import com.pawmento.community.application.port.in.CommentResult;

public record CommentResponse(
		Long commentId,
		Long authorId,
		String authorNickname,
		String authorTag,
		String body,
		Instant createdAt,
		boolean edited) {

	static CommentResponse from(CommentResult result) {
		return new CommentResponse(result.commentId(), result.authorId(), result.authorNickname(), result.authorTag(),
				result.body(), result.createdAt(), result.edited());
	}

}
