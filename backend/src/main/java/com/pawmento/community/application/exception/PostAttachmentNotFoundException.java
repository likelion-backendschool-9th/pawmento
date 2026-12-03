package com.pawmento.community.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

public class PostAttachmentNotFoundException extends ResourceNotFoundException {

	public PostAttachmentNotFoundException() {
		super("글에 첨부된 이미지를 찾을 수 없어요.");
	}
}
