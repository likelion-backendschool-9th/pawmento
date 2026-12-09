package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.CreatePostCommand;
import com.pawmento.community.application.port.in.CreatePostUseCase;
import com.pawmento.community.application.port.out.LoadPostCategoryPort;
import com.pawmento.community.application.port.out.SavePostPort;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostCategory;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CreatePostService implements CreatePostUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostCategoryPort loadPostCategoryPort;
	private final SavePostPort savePostPort;
	private final PostAttachmentService attachments;

	@Override
	@Transactional
	public Long create(CreatePostCommand command) {
		communityAccess.requireWriteAccess(command.memberId());
		PostCategory category = PostLookup.requireActiveCategory(loadPostCategoryPort, command.category());
		Post post = Post.create(command.memberId(), category, command.title(), command.body());
		Long postId = savePostPort.save(post);
		attachments.replace(command.memberId(), postId, List.of(), command.attachmentIds());
		return postId;
	}

}
