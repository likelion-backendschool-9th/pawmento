package com.pawmento.community.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.PostNotFoundException;
import com.pawmento.community.application.port.in.CreateCommentCommand;
import com.pawmento.community.application.port.in.CreateCommentUseCase;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.SaveCommentPort;
import com.pawmento.community.domain.Comment;
import com.pawmento.community.domain.Post;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CreateCommentService implements CreateCommentUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final SaveCommentPort saveCommentPort;

	@Override
	@Transactional
	public Long create(CreateCommentCommand command) {
		communityAccess.requireWriteAccess(command.memberId());
		Post post = loadPostPort.findVisibleByIdForInteraction(command.postId()).orElseThrow(PostNotFoundException::new);
		Comment comment = Comment.create(post.getId(), command.memberId(), command.body());
		return saveCommentPort.save(comment);
	}

}
