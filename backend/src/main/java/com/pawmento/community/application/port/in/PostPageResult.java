package com.pawmento.community.application.port.in;

import java.util.List;

// nextCursor는 더 불러올 글이 없으면 null이다. totalCount는 작성자별 목록의 첫 페이지에만 있다 (#361-S3)
public record PostPageResult(List<PostSummaryResult> posts, Long nextCursor, Long totalCount) {

	// 카테고리 목록처럼 개수를 세지 않는 페이지
	public PostPageResult(List<PostSummaryResult> posts, Long nextCursor) {
		this(posts, nextCursor, null);
	}

}
