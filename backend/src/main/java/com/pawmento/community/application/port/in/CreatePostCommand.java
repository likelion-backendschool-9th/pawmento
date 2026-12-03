package com.pawmento.community.application.port.in;

import java.util.List;

public record CreatePostCommand(Long memberId, String category, String title, String body, List<Long> attachmentIds) {

	public CreatePostCommand(Long memberId, String category, String title, String body) {
		this(memberId, category, title, body, null);
	}

	public CreatePostCommand {
		attachmentIds = PostAttachmentIds.copy(attachmentIds);
		attachmentIds = attachmentIds == null ? List.of() : attachmentIds;
	}
}
