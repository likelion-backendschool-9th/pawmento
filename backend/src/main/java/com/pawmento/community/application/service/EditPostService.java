package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.port.in.EditPostCommand;
import com.pawmento.community.application.port.in.EditPostUseCase;
import com.pawmento.community.application.port.in.PostResult;
import com.pawmento.community.application.port.out.CountPostCommentsPort;
import com.pawmento.community.application.port.out.LoadPostAuthorsPort;
import com.pawmento.community.application.port.out.LoadPostBookmarksPort;
import com.pawmento.community.application.port.out.LoadPostCategoryPort;
import com.pawmento.community.application.port.out.LoadPostLikesPort;
import com.pawmento.community.application.port.out.LoadPostPort;
import com.pawmento.community.application.port.out.LoadPostViewCountsPort;
import com.pawmento.community.application.port.out.PostAttachmentsPort;
import com.pawmento.community.application.port.out.UpdatePostPort;
import com.pawmento.community.domain.Post;
import com.pawmento.community.domain.PostCategory;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class EditPostService implements EditPostUseCase {

	private final CommunityAccess communityAccess;
	private final LoadPostPort loadPostPort;
	private final LoadPostCategoryPort loadPostCategoryPort;
	private final UpdatePostPort updatePostPort;
	private final LoadPostAuthorsPort loadPostAuthorsPort;
	private final PostAttachmentsPort postAttachmentsPort;
	private final PostAttachmentService attachments;
	private final CountPostCommentsPort countPostCommentsPort;
	private final LoadPostLikesPort loadPostLikesPort;
	private final LoadPostBookmarksPort loadPostBookmarksPort;
	private final LoadPostViewCountsPort loadPostViewCountsPort;

	@Override
	@Transactional
	public PostResult edit(EditPostCommand command) {
		communityAccess.requireWriteAccess(command.memberId());
		Post post = PostLookup.requirePostForMember(loadPostPort, command.postId(), command.memberId());
		post.requireEditableBy(command.memberId());
		PostCategory category = PostLookup.requireActiveCategory(loadPostCategoryPort, command.category());
		post.edit(command.memberId(), category, command.title(), command.body());
		// 고친 시각은 저장할 때 정해지므로 저장된 글로 돌려준다
		Post saved = updatePostPort.update(post);
		List<Long> previous = postAttachmentsPort.findIds(saved.getId());
		List<Long> requested = command.attachmentIds();
		if (requested != null) {
			attachments.replace(command.memberId(), saved.getId(), previous, requested);
		}
		long commentCount = countPostCommentsPort.countByPostIds(List.of(saved.getId())).getOrDefault(saved.getId(), 0L);
		return PostResult.from(saved,
				loadPostAuthorsPort.loadAuthorsWithAvatars(List.of(saved.getAuthorId())).get(saved.getAuthorId()),
				requested == null ? previous : requested, commentCount, loadPostViewCountsPort.load(saved.getId()),
				loadPostLikesPort.load(saved.getId(), command.memberId()),
				loadPostBookmarksPort.load(saved.getId(), command.memberId()));
	}

}
