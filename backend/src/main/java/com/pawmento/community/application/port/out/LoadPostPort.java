package com.pawmento.community.application.port.out;

import java.util.List;
import java.util.Optional;

import com.pawmento.community.domain.Post;

// 지운 글은 돌려주지 않는다
public interface LoadPostPort {

	Optional<Post> findById(Long postId);

	// findById와 같지만 공유 잠금으로 읽는다. 트랜잭션이 끝날 때까지 그 글을 지우거나 고치는 쪽이 기다린다 (#155-S29)
	Optional<Post> findForShare(Long postId);

	// 카테고리의 글을 최신순(id 내림차순)으로 limit개까지 돌려준다. cursor가 있으면 id < cursor인 글만 고른다
	List<Post> findPage(Long categoryId, Long cursor, int limit);

	// 작성자의 글을 카테고리와 상관없이 같은 방식으로 돌려준다 (#361-S3)
	List<Post> findPageByAuthor(Long authorId, Long cursor, int limit);

	// 작성자의 지우지 않은 글 수 (#361-S3)
	long countByAuthor(Long authorId);

}
