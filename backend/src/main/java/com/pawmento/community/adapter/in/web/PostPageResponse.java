package com.pawmento.community.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.pawmento.community.application.port.in.PostPageResult;
import com.pawmento.community.application.port.in.PostSummaryResult;

// nextCursor가 null이면 더 불러올 글이 없다. totalCount는 작성자별 목록의 첫 페이지에만 있고 나머지는 null이다 (#361-S3)
public record PostPageResponse(List<Item> posts, Long nextCursor, Long totalCount) {

	// authorTag가 null이면 탈퇴한 작성자다. 화면은 작성자 링크를 걸지 않는다 (#361-S18)
	public record Item(
			Long postId,
			String category,
			String categoryName,
			String title,
			String preview,
			Long authorId,
			String authorNickname,
			String authorTag,
			Instant createdAt,
			String thumbnailUrl,
			Long commentCount,
			Long viewCount,
			Long likeCount,
			Boolean liked,
			Long bookmarkCount,
			Boolean bookmarked,
			boolean hidden) {

		static Item from(PostSummaryResult result) {
			return new Item(result.postId(), result.category(), result.categoryName(), result.title(),
					result.preview(), result.authorId(), result.authorNickname(), result.authorTag(),
					result.createdAt(), result.firstAttachmentId() == null ? null
							: PostResponse.Attachment.from(result.postId(), result.firstAttachmentId()).thumbnailUrl(),
					result.commentCount(), result.viewCount(), result.likeCount(), result.liked(),
					result.bookmarkCount(), result.bookmarked(), result.hidden());
		}

	}

	static PostPageResponse from(PostPageResult result) {
		return new PostPageResponse(result.posts().stream().map(Item::from).toList(), result.nextCursor(),
				result.totalCount());
	}

}
