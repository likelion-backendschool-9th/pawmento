package com.pawmento.community.application.port.in;

// 한 회원이 쓴 글을 카테고리와 상관없이 최신순으로 본다. 피드가 쓴다 (#361-S3)
public interface ListAuthorPostsUseCase {

	PostPageResult list(ListAuthorPostsQuery query);

}
