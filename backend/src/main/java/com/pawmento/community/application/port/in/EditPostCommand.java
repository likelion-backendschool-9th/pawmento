package com.pawmento.community.application.port.in;

import java.util.List;

public record EditPostCommand(Long memberId, Long postId, String category, String title, String body, List<Long> attachmentIds) {

	public EditPostCommand(Long memberId, Long postId, String category, String title, String body) {
		this(memberId, postId, category, title, body, null);
	}

	public EditPostCommand {
		attachmentIds = PostAttachmentIds.copy(attachmentIds);
	}
}
