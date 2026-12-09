package com.pawmento.notice.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

public final class NoticeAdminDeniedException extends PermissionDeniedException {
	public NoticeAdminDeniedException() {
		super("관리자만 공지를 쓰고 고치고 지울 수 있어요.");
	}
}
