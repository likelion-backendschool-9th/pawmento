package com.pawmento.community.application.port.in;

import java.time.Instant;

import com.pawmento.community.application.port.out.LoadPostAuthorsPort.PostAuthor;
import com.pawmento.community.domain.Comment;

public record CommentResult(
		Long commentId,
		Long authorId,
		String authorNickname,
		String authorTag,
		String authorAvatarUrl,
		String body,
		Instant createdAt,
		boolean edited) {

	public static CommentResult from(Comment comment, PostAuthor author) {
		return new CommentResult(comment.getId(), author.visibleId(comment.getAuthorId()), author.nickname(), author.tag(),
				author.avatarUrl(), comment.getBody(), comment.getCreatedAt(), comment.getEditedAt() != null);
	}

}
