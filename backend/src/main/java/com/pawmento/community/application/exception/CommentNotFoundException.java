package com.pawmento.community.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

public class CommentNotFoundException extends ResourceNotFoundException {
	public CommentNotFoundException() {
		super("댓글을 찾을 수 없습니다.");
	}
}
