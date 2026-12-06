package com.pawmento.community.adapter.in.web;

import java.util.List;

import com.pawmento.community.application.port.in.CommentPageResult;

public record CommentPageResponse(List<CommentResponse> comments, Long nextCursor) {

	static CommentPageResponse from(CommentPageResult result) {
		return new CommentPageResponse(result.comments().stream().map(CommentResponse::from).toList(),
				result.nextCursor());
	}

}
