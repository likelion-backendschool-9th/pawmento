package com.pawmento.community.application.port.out;

import java.util.List;
import java.util.Optional;

import com.pawmento.community.domain.Comment;

public interface LoadCommentPort {

	// 지워지지 않은 공개 글에서 요청한 댓글을 찾는다
	Optional<Comment> findVisibleComment(Long postId, Long commentId);

	// 공개 글의 댓글과 숨긴 글에 요청 회원이 쓴 댓글을 찾는다. 지운 글과 댓글은 제외한다
	Optional<Comment> findCommentForDeletion(Long postId, Long commentId, Long memberId);

	// 공개 글의 지워지지 않은 댓글만 돌려준다
	// 글의 댓글을 오래된 순(id 오름차순)으로 limit개까지 돌려준다. cursor가 있으면 id > cursor인 댓글만 고른다
	List<Comment> findCommentPage(Long postId, Long cursor, int limit);

}
