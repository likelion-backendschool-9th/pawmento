package com.pawmento.community.application.port.in;

import java.time.Instant;

import com.pawmento.community.application.port.out.LoadPostAuthorsPort.PostAuthor;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostBookmarkState;
import com.pawmento.community.domain.PostLikeState;

// 목록 한 줄. 본문은 앞부분(preview)만 준다. 작성자 표시 정보는 LoadPostAuthorsPort가 채운다 (#361-S3, #361-S18)
public record PostSummaryResult(
		Long postId,
		String category,
		String categoryName,
		String title,
		String preview,
		Long authorId,
		String authorNickname,
		String authorTag,
		Instant createdAt,
		Long firstAttachmentId,
		Long commentCount,
		Long viewCount,
		Long likeCount,
		Boolean liked,
		Long bookmarkCount,
		Boolean bookmarked,
		boolean hidden) {

	public static final int PREVIEW_LENGTH = 100;

	public static PostSummaryResult from(Post post, PostAuthor author, Long firstAttachmentId, long commentCount,
			long viewCount, PostLikeState likes, PostBookmarkState bookmarks) {
		boolean hidden = post.isHidden();
		return new PostSummaryResult(post.getId(), post.getCategory().getCode(), post.getCategory().getName(),
				post.getTitle(), hidden ? null : preview(post.getBody()), author.visibleId(post.getAuthorId()),
				author.nickname(), author.tag(), post.getCreatedAt(), hidden ? null : firstAttachmentId,
				hidden ? null : commentCount, hidden ? null : viewCount, hidden ? null : likes.likeCount(),
				hidden ? null : likes.liked(),
				hidden ? null : bookmarks.bookmarkCount(), hidden ? null : bookmarks.bookmarked(), hidden);
	}

	// 이모지처럼 두 칸을 쓰는 글자가 반으로 잘리지 않게 코드 포인트 기준으로 자른다
	private static String preview(String body) {
		if (body.codePointCount(0, body.length()) <= PREVIEW_LENGTH) {
			return body;
		}
		return body.substring(0, body.offsetByCodePoints(0, PREVIEW_LENGTH));
	}

}
