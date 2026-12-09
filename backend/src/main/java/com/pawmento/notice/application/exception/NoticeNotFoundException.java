package com.pawmento.notice.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

public final class NoticeNotFoundException extends ResourceNotFoundException {
	public NoticeNotFoundException() {
		super("이미 지워졌거나 없는 공지예요.");
	}
}
