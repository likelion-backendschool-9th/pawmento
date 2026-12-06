package com.pawmento.community.application.port.out;

import java.util.List;
import java.util.Optional;

import com.pawmento.community.domain.Post;

// 지운 글은 돌려주지 않는다
public interface LoadPostPort {

	Optional<Post> findById(Long postId);

	// 글 행에 공유 잠금을 건 뒤 공개 상태를 읽는다. 잠금은 호출자의 트랜잭션이 끝날 때까지 유지한다
	Optional<Post> findByIdForCommentCreation(Long postId);

	// 카테고리의 글을 최신순(id 내림차순)으로 limit개까지 돌려준다. cursor가 있으면 id < cursor인 글만 고른다
	List<Post> findPage(Long categoryId, Long cursor, int limit);

	// 작성자의 글을 카테고리와 상관없이 같은 방식으로 돌려준다 (#361-S3).
	// withImage가 true면 첨부가 있는 글만, false면 없는 글만, null이면 모두다 (#361-S15)
	List<Post> findPageByAuthor(Long authorId, Boolean withImage, Long cursor, int limit);

	// 같은 조건의 지우지 않은 글 수 (#361-S3, S15)
	long countByAuthor(Long authorId, Boolean withImage);

}
