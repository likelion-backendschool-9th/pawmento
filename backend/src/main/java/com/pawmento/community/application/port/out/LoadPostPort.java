package com.pawmento.community.application.port.out;

import java.util.List;
import java.util.Optional;

import com.pawmento.community.domain.Post;

// 지운 글은 돌려주지 않는다
public interface LoadPostPort {

	Optional<Post> findById(Long postId);

	// 지운 글은 돌려주지 않는다. 글 행의 쓰기 잠금은 트랜잭션이 끝날 때까지 유지한다
	Optional<Post> findByIdForUpdate(Long postId);

	// 댓글 작성·수정과 좋아요 변경 전에 글 행에 공유 잠금을 건다. 공개 글만 돌려주며 잠금은 트랜잭션이 끝날 때까지 유지한다
	Optional<Post> findVisibleByIdForInteraction(Long postId);

	// 카테고리의 글을 최신순(id 내림차순)으로 limit개까지 돌려준다. cursor가 있으면 id < cursor인 글만 고른다
	List<Post> findPage(Long categoryId, Long cursor, int limit);

	// 작성자의 글을 카테고리와 상관없이 같은 방식으로 돌려준다 (#361-S3).
	// withImage가 true면 첨부가 있는 글만, false면 없는 글만, null이면 모두다 (#361-S15)
	List<Post> findPageByAuthor(Long authorId, boolean includeHidden, Boolean withImage, Long cursor, int limit);

	// 커서를 제외한 목록과 같은 조건으로 센다 (#361-S3, S15)
	long countByAuthor(Long authorId, boolean includeHidden, Boolean withImage);

}
