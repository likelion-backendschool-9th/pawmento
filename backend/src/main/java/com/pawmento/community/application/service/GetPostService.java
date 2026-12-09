package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.GetPostQuery;
import com.pawmento.community.application.port.in.GetPostUseCase;
import com.pawmento.community.application.port.in.PostResult;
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
public class GetPostService implements GetPostUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final LoadPostAuthorsPort loadPostAuthorsPort;
	private final PostAttachmentsPort postAttachmentsPort;
	private final CountPostCommentsPort countPostCommentsPort;
	private final LoadPostLikesPort loadPostLikesPort;
	private final LoadPostBookmarksPort loadPostBookmarksPort;
	private final LoadPostViewCountsPort loadPostViewCountsPort;

	// 사용하지 않는 카테고리의 글도 상세는 그대로 보여 준다
	@Override
	@Transactional(readOnly = true)
	public PostResult get(GetPostQuery query) {
		communityAccess.requireAccess(query.memberId());
		Post post = PostLookup.requirePostForMember(loadPostPort, query.postId(), query.memberId());
		PostAuthor author = loadPostAuthorsPort.loadAuthorsWithAvatars(List.of(post.getAuthorId())).get(post.getAuthorId());
		if (post.isHidden()) {
			return PostResult.from(post, author, List.of(), null, null, PostLikeState.EMPTY, PostBookmarkState.EMPTY);
		}
		long commentCount = countPostCommentsPort.countByPostIds(List.of(post.getId())).getOrDefault(post.getId(), 0L);
		return PostResult.from(post, author, postAttachmentsPort.findIds(post.getId()), commentCount,
			loadPostViewCountsPort.load(post.getId()),
			loadPostLikesPort.load(post.getId(), query.memberId()),
			loadPostBookmarksPort.load(post.getId(), query.memberId()));
	}

}
