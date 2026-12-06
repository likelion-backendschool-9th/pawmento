package com.pawmento.community.application.port.out;

import java.util.List;
import java.util.Optional;

import com.pawmento.community.domain.Comment;

public interface LoadCommentPort {

	// 요청한 글에 속한 댓글만 찾는다. 댓글이나 글이 없거나 지워졌으면 빈 값을 돌려준다
	Optional<Comment> findVisibleComment(Long postId, Long commentId);

	// 지운 댓글은 돌려주지 않는다
	// 글의 댓글을 오래된 순(id 오름차순)으로 limit개까지 돌려준다. cursor가 있으면 id > cursor인 댓글만 고른다
	List<Comment> findCommentPage(Long postId, Long cursor, int limit);

}
