package com.pawmento.community.application.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.community.application.exception.PostAttachmentNotFoundException;
import com.pawmento.community.application.port.in.GetPostAttachmentQuery;
import com.pawmento.community.application.port.in.GetPostAttachmentUseCase;
import com.pawmento.community.application.port.out.PostAttachmentsPort;
import com.pawmento.community.application.port.out.PostMediaPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class PostAttachmentService implements GetPostAttachmentUseCase {

	private final CommunityAccess communityAccess;
	private final PostAttachmentsPort attachments;
	private final PostMediaPort media;

	// 글을 저장한 트랜잭션에서 미디어 자산을 잠근 뒤 연결과 참조 수를 바꾼다.
	void replace(Long memberId, Long postId, List<Long> previous, List<Long> requested) {
		if (previous.equals(requested)) {
			return;
		}
		media.lockReferences(memberId, previous, requested);
		attachments.replace(postId, requested);
		media.changeReferences(memberId, previous, requested);
	}

	@Override
	@Transactional(readOnly = true)
	public File get(GetPostAttachmentQuery query) {
		communityAccess.requireAccess(query.memberId());
		if (!attachments.existsForVisiblePost(query.postId(), query.assetId())) {
			throw new PostAttachmentNotFoundException();
		}
		return media.getFile(query.assetId(), query.thumbnail());
	}
}
