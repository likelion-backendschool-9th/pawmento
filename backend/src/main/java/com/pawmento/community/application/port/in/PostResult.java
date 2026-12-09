package com.pawmento.community.application.port.in;

import java.time.Instant;
import java.util.List;

import com.pawmento.community.application.port.out.LoadPostAuthorsPort.PostAuthor;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostBookmarkState;
import com.pawmento.community.domain.PostLikeState;

// 작성자 표시 정보는 LoadPostAuthorsPort가 채운다 (#361-S3, #361-S18)
public record PostResult(
		Long postId,
		String category,
		String categoryName,
		String title,
		String body,
		Long authorId,
		String authorNickname,
		String authorTag,
		String authorAvatarUrl,
		Instant createdAt,
		Instant updatedAt,
		List<Long> attachmentIds,
		Long commentCount,
		Long viewCount,
		Long likeCount,
		Boolean liked,
		Long bookmarkCount,
		Boolean bookmarked,
		boolean hidden,
		String hiddenNotice) {

	private static final String HIDDEN_NOTICE = "운영 정책에 따라 숨겨진 글이에요.";

	public static PostResult from(Post post, PostAuthor author, List<Long> attachmentIds, Long commentCount,
			Long viewCount, PostLikeState likes, PostBookmarkState bookmarks) {
		boolean hidden = post.isHidden();
		return new PostResult(post.getId(), post.getCategory().getCode(), post.getCategory().getName(),
				post.getTitle(), hidden ? null : post.getBody(), author.visibleId(post.getAuthorId()), author.nickname(),
				author.tag(), author.avatarUrl(), post.getCreatedAt(), post.getUpdatedAt(), hidden ? List.of() : attachmentIds,
				hidden ? null : commentCount, hidden ? null : viewCount,
				hidden ? null : likes.likeCount(), hidden ? null : likes.liked(),
				hidden ? null : bookmarks.bookmarkCount(), hidden ? null : bookmarks.bookmarked(),
				hidden, hidden ? HIDDEN_NOTICE : null);
	}

}
