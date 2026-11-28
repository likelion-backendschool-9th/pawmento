package com.pawmento.community.application.port.in;

import com.pawmento.community.domain.Post;

// 신고 스냅샷에 담을 글의 값. 작성자 확인과 기각 뒤 재신고 판정을 위해 작성자 id와 버전을 함께 준다
public record PostForReportResult(
		Long postId,
		Long authorId,
		String title,
		String body,
		String categoryCode,
		Long version) {

	public static PostForReportResult from(Post post) {
		return new PostForReportResult(post.getId(), post.getAuthorId(), post.getTitle(), post.getBody(),
				post.getCategory().getCode(), post.getVersion());
	}

}
