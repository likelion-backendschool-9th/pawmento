package com.pawmento.community.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.CommentNotFoundException;
import com.pawmento.community.application.port.in.DeleteCommentCommand;
import com.pawmento.community.application.port.in.DeleteCommentUseCase;
import com.pawmento.community.application.port.out.LoadCommentPort;
import com.pawmento.community.application.port.out.UpdateCommentPort;
import com.pawmento.community.domain.Comment;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeleteCommentService implements DeleteCommentUseCase {

	private final CommunityAccess communityAccess;
	private final LoadCommentPort loadCommentPort;
	private final UpdateCommentPort updateCommentPort;

	@Override
	@Transactional
	public void delete(DeleteCommentCommand command) {
		communityAccess.requireAccess(command.memberId());
		Comment comment = loadCommentPort.findCommentForDeletion(command.postId(), command.commentId(), command.memberId())
			.orElseThrow(CommentNotFoundException::new);
		comment.delete(command.memberId());
		updateCommentPort.update(comment);
	}

}
