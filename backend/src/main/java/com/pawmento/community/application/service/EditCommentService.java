package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.CommentNotFoundException;
import com.pawmento.community.application.port.in.CommentResult;
import com.pawmento.community.application.port.in.EditCommentCommand;
import com.pawmento.community.application.port.in.EditCommentUseCase;
import com.pawmento.community.application.port.out.LoadCommentPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.UpdateCommentPort;
import com.pawmento.community.domain.Comment;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class EditCommentService implements EditCommentUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final LoadCommentPort loadCommentPort;
	private final UpdateCommentPort updateCommentPort;
	private final LoadPostAuthorsPort loadPostAuthorsPort;

	@Override
	@Transactional
	public CommentResult edit(EditCommentCommand command) {
		communityAccess.requireWriteAccess(command.memberId());
		loadPostPort.findVisibleByIdForInteraction(command.postId()).orElseThrow(CommentNotFoundException::new);
		Comment comment = loadCommentPort.findVisibleComment(command.postId(), command.commentId())
			.orElseThrow(CommentNotFoundException::new);
		comment.edit(command.memberId(), command.body());
		Comment saved = updateCommentPort.update(comment);
		Long authorId = saved.getAuthorId();
		return CommentResult.from(saved, loadPostAuthorsPort.loadAuthorsWithAvatars(List.of(authorId)).get(authorId));
	}

}
