package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.DeletePostCommand;
import com.pawmento.community.application.port.in.DeletePostUseCase;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.PostAttachmentsPort;
import com.pawmento.community.application.port.out.UpdatePostPort;
import com.pawmento.community.domain.Post;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeletePostService implements DeletePostUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final UpdatePostPort updatePostPort;
	private final PostAttachmentsPort postAttachmentsPort;
	private final PostAttachmentService attachments;

	// 행을 지우지 않고 지운 글로 표시한다(soft delete)
	@Override
	@Transactional
	public void delete(DeletePostCommand command) {
		communityAccess.requireAccess(command.memberId());
		Post post = PostLookup.requirePostForMember(loadPostPort, command.postId(), command.memberId());
		post.delete(command.memberId());
		updatePostPort.update(post);
		attachments.replace(command.memberId(), post.getId(), postAttachmentsPort.findIds(post.getId()), List.of());
	}

}
