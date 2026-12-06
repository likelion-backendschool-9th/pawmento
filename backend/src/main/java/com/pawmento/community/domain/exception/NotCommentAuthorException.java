package com.pawmento.community.domain.exception;

import com.pawmento.global.exception.PermissionDeniedException;

// 작성자가 아닌 회원이 댓글을 고치거나 지우려 했다
public class NotCommentAuthorException extends PermissionDeniedException {
	public NotCommentAuthorException() {
		super("작성자만 댓글을 고치거나 지울 수 있습니다.");
	}
}
