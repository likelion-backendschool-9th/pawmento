package com.pawmento.community.adapter.in.web;

import java.time.Instant;

import com.pawmento.community.application.port.in.PostResult;

// authorTag가 null이면 탈퇴한 작성자다. 화면은 작성자 링크를 걸지 않는다 (#361-S18)
public record PostResponse(
		Long postId,
		String category,
		String categoryName,
		String title,
		String body,
		Long authorId,
		String authorNickname,
		String authorTag,
		Instant createdAt,
		Instant updatedAt) {

	static PostResponse from(PostResult result) {
		return new PostResponse(result.postId(), result.category(), result.categoryName(), result.title(),
				result.body(), result.authorId(), result.authorNickname(), result.authorTag(), result.createdAt(),
				result.updatedAt());
	}

}
