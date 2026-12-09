package com.pawmento.community.application.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.PostNotFoundException;
import com.pawmento.community.application.port.in.CommentPageResult;
import com.pawmento.community.application.port.in.CommentResult;
import com.pawmento.community.application.port.in.ListCommentsQuery;
import com.pawmento.community.application.port.in.ListCommentsUseCase;
import com.pawmento.community.application.port.out.LoadCommentPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort.PostAuthor;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.domain.Comment;
import com.pawmento.community.domain.Post;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListCommentsService implements ListCommentsUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final LoadCommentPort loadCommentPort;
	private final LoadPostAuthorsPort loadPostAuthorsPort;

	@Override
	@Transactional(readOnly = true)
	public CommentPageResult list(ListCommentsQuery query) {
		communityAccess.requireAccess(query.memberId());
		Post post = PostLookup.requirePost(loadPostPort, query.postId());
		if (post.isHidden()) {
			throw new PostNotFoundException();
		}
		int size = query.size();

		// 하나 더 읽어서 다음 페이지가 있는지 본다
		List<Comment> found = loadCommentPort.findCommentPage(post.getId(), query.cursor(), size + 1);
		boolean hasNext = found.size() > size;
		List<Comment> page = hasNext ? found.subList(0, size) : found;
		Long nextCursor = hasNext ? page.get(page.size() - 1).getId() : null;

		Map<Long, PostAuthor> authors = loadPostAuthorsPort.loadAuthorsWithAvatars(
				page.stream().map(Comment::getAuthorId).toList());
		return new CommentPageResult(
				page.stream().map(comment -> CommentResult.from(comment, authors.get(comment.getAuthorId()))).toList(),
				nextCursor);
	}

}
