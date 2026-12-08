package com.pawmento.community.adapter.out.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.pawmento.community.application.port.in.HasPostAttachmentUseCase;
import com.pawmento.community.application.port.out.PostAttachmentsPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class PostAttachmentPersistenceAdapter implements PostAttachmentsPort, HasPostAttachmentUseCase {

	private final PostAttachmentJpaRepository attachments;
	private final PostJpaRepository posts;

	@Override
	public List<Long> findIds(Long postId) {
		return attachments.findIds(postId);
	}

	@Override
	public Map<Long, Long> findFirstIds(List<Long> postIds) {
		if (postIds.isEmpty()) {
			return Map.of();
		}
		return attachments.findFirst(postIds).stream().collect(Collectors.toMap(
				PostAttachmentJpaRepository.FirstAttachment::getPostId,
				PostAttachmentJpaRepository.FirstAttachment::getAssetId));
	}

	@Override
	public boolean existsForVisiblePost(Long postId, Long assetId) {
		return attachments.existsByPost_IdAndPost_DeletedAtIsNullAndPost_HiddenAtIsNullAndAssetId(postId, assetId);
	}

	@Override
	public boolean exists(Long assetId) {
		return attachments.existsByAssetId(assetId);
	}

	@Override
	public long countByAssetId(Long assetId) {
		return attachments.countByAssetId(assetId);
	}

	@Override
	public void replace(Long postId, List<Long> attachmentIds) {
		attachments.deleteForPost(postId);
		if (attachmentIds.isEmpty()) {
			return;
		}
		var post = posts.getReferenceById(postId);
		var rows = new ArrayList<PostAttachmentJpaEntity>(attachmentIds.size());
		for (int i = 0; i < attachmentIds.size(); i++) {
			rows.add(new PostAttachmentJpaEntity(post, attachmentIds.get(i), i));
		}
		attachments.saveAll(rows);
	}
}
