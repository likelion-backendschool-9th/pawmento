package com.pawmento.community.application.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.ListPostsQuery;
import com.pawmento.community.application.port.in.ListPostsUseCase;
import com.pawmento.community.application.port.in.ListReactedPostsQuery;
import com.pawmento.community.application.port.in.ListReactedPostsUseCase;
import com.pawmento.community.application.port.in.PostPageResult;
import com.pawmento.community.application.port.in.PostSummaryResult;
import com.pawmento.community.application.port.out.CountPostCommentsPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort.PostAuthor;
import com.pawmento.community.application.port.out.LoadPostBookmarksPort;
import com.pawmento.community.application.port.out.LoadPostCategoryPort;
import com.pawmento.community.application.port.out.LoadPostLikesPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.LoadPostViewCountsPort;
import com.pawmento.community.application.port.out.LoadReactedPostsPort;
import com.pawmento.community.application.port.out.LoadReactedPostsPort.ReactedPost;
import com.pawmento.community.application.port.out.PostAttachmentsPort;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostBookmarkState;
import com.pawmento.community.domain.PostCategory;
import com.pawmento.community.domain.PostLikeState;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListPostsService implements ListPostsUseCase, ListReactedPostsUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostCategoryPort loadPostCategoryPort;
	private final LoadPostPort loadPostPort;
	private final LoadReactedPostsPort loadReactedPostsPort;
	private final LoadPostAuthorsPort loadPostAuthorsPort;
	private final PostAttachmentsPort postAttachmentsPort;
	private final CountPostCommentsPort countPostCommentsPort;
	private final LoadPostLikesPort loadPostLikesPort;
	private final LoadPostBookmarksPort loadPostBookmarksPort;
	private final LoadPostViewCountsPort loadPostViewCountsPort;

	@Override
	@Transactional(readOnly = true)
	public PostPageResult list(ListPostsQuery query) {
		communityAccess.requireAccess(query.memberId());
		int size = query.size();
		PostCategory category = PostLookup.requireActiveCategory(loadPostCategoryPort, query.category());

		// 하나 더 읽어서 다음 페이지가 있는지 본다
		List<Post> found = loadPostPort.findPage(category.getId(), query.cursor(), size + 1);
		boolean hasNext = found.size() > size;
		List<Post> page = hasNext ? found.subList(0, size) : found;
		Long nextCursor = hasNext ? page.get(page.size() - 1).getId() : null;
		return new PostPageResult(summarize(page, query.memberId()), nextCursor);
	}

	@Override
	@Transactional(readOnly = true)
	public PostPageResult listReacted(ListReactedPostsQuery query) {
		communityAccess.requireAccess(query.memberId());
		int size = query.size();
		List<ReactedPost> found = switch (query.reaction()) {
			case LIKE -> loadReactedPostsPort.findLikedPage(query.memberId(), query.cursor(), size + 1);
			case BOOKMARK -> loadReactedPostsPort.findBookmarkedPage(query.memberId(), query.cursor(), size + 1);
		};
		boolean hasNext = found.size() > size;
		List<ReactedPost> page = hasNext ? found.subList(0, size) : found;
		Long nextCursor = hasNext ? page.getLast().reactionId() : null;
		return new PostPageResult(summarize(page.stream().map(ReactedPost::post).toList(), query.memberId()), nextCursor);
	}

	private List<PostSummaryResult> summarize(List<Post> page, Long memberId) {
		// 한 페이지의 작성자를 한 번에 읽는다 (#361-S3, #361-S18)
		Map<Long, PostAuthor> authors = loadPostAuthorsPort.loadAuthors(page.stream().map(Post::getAuthorId).toList());
		List<Long> postIds = page.stream().map(Post::getId).toList();
		Map<Long, Long> firstAttachments = postAttachmentsPort.findFirstIds(postIds);
		Map<Long, Long> commentCounts = countPostCommentsPort.countByPostIds(postIds);
		Map<Long, Long> viewCounts = loadPostViewCountsPort.loadByPostIds(postIds);
		Map<Long, PostLikeState> likes = loadPostLikesPort.loadByPostIds(postIds, memberId);
		Map<Long, PostBookmarkState> bookmarks = loadPostBookmarksPort.loadByPostIds(postIds, memberId);
		return page.stream()
			.map(post -> PostSummaryResult.from(post, authors.get(post.getAuthorId()),
					firstAttachments.get(post.getId()), commentCounts.getOrDefault(post.getId(), 0L),
					viewCounts.getOrDefault(post.getId(), 0L),
					likes.getOrDefault(post.getId(), PostLikeState.EMPTY),
					bookmarks.getOrDefault(post.getId(), PostBookmarkState.EMPTY)))
			.toList();
	}

}
