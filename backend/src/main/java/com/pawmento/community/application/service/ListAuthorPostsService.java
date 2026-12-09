package com.pawmento.community.application.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.ListAuthorPostsQuery;
import com.pawmento.community.application.port.in.ListAuthorPostsUseCase;
import com.pawmento.community.application.port.in.PostMediaFilter;
import com.pawmento.community.application.port.in.PostPageResult;
import com.pawmento.community.application.port.in.PostSummaryResult;
import com.pawmento.community.application.port.out.CountPostCommentsPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort.PostAuthor;
import com.pawmento.community.application.port.out.LoadPostBookmarksPort;
import com.pawmento.community.application.port.out.LoadPostLikesPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.LoadPostViewCountsPort;
import com.pawmento.community.application.port.out.PostAttachmentsPort;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostBookmarkState;
import com.pawmento.community.domain.PostLikeState;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListAuthorPostsService implements ListAuthorPostsUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final LoadPostAuthorsPort loadPostAuthorsPort;
	private final PostAttachmentsPort postAttachmentsPort;
	private final CountPostCommentsPort countPostCommentsPort;
	private final LoadPostLikesPort loadPostLikesPort;
	private final LoadPostBookmarksPort loadPostBookmarksPort;
	private final LoadPostViewCountsPort loadPostViewCountsPort;

	@Override
	@Transactional(readOnly = true)
	public PostPageResult list(ListAuthorPostsQuery query) {
		communityAccess.requireAccess(query.memberId());
		Long authorId = query.authorId();
		PostAuthor author = loadPostAuthorsPort.loadAuthors(List.of(authorId)).get(authorId);
		if (author == null || author.isWithdrawn()) {
			Long totalCount = query.cursor() == null ? 0L : null;
			return new PostPageResult(List.of(), null, totalCount);
		}

		int size = query.size();
		boolean includeHidden = authorId.equals(query.memberId());
		Boolean withImage = withImage(query.media());

		// 하나 더 읽어서 다음 페이지가 있는지 본다
		List<Post> found = loadPostPort.findPageByAuthor(authorId, includeHidden, withImage, query.cursor(), size + 1);
		boolean hasNext = found.size() > size;
		List<Post> page = hasNext ? found.subList(0, size) : found;
		Long nextCursor = hasNext ? page.get(page.size() - 1).getId() : null;

		// 개수는 첫 페이지에서만 센다. 다음 페이지마다 count 쿼리가 더 돌지 않게 한다.
		// 필터를 주면 같은 조건으로 센다. "이 목록의 전체 개수"라는 뜻이 탭마다 같다 (#361-S15)
		Long totalCount = query.cursor() == null ? loadPostPort.countByAuthor(authorId, includeHidden, withImage) : null;

		List<Long> postIds = page.stream().filter(post -> !post.isHidden()).map(Post::getId).toList();
		Map<Long, Long> firstAttachments = postAttachmentsPort.findFirstIds(postIds);
		Map<Long, Long> commentCounts = countPostCommentsPort.countByPostIds(postIds);
		Map<Long, Long> viewCounts = loadPostViewCountsPort.loadByPostIds(postIds);
		Map<Long, PostLikeState> likes = loadPostLikesPort.loadByPostIds(postIds, query.memberId());
		Map<Long, PostBookmarkState> bookmarks = loadPostBookmarksPort.loadByPostIds(postIds, query.memberId());
		return new PostPageResult(
				page.stream()
					.map(post -> PostSummaryResult.from(post, author,
							firstAttachments.get(post.getId()), commentCounts.getOrDefault(post.getId(), 0L),
							viewCounts.getOrDefault(post.getId(), 0L),
							likes.getOrDefault(post.getId(), PostLikeState.EMPTY),
							bookmarks.getOrDefault(post.getId(), PostBookmarkState.EMPTY)))
					.toList(),
				nextCursor, totalCount);
	}

	// 입력 조건을 저장소 조건으로 바꾼다. 저장소 어댑터가 입력 포트의 enum을 알지 않게 한다
	private static Boolean withImage(PostMediaFilter media) {
		if (media == null) {
			return null;
		}
		return media == PostMediaFilter.IMAGE;
	}
}
