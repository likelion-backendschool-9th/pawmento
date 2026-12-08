package com.pawmento.inquiry.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

public final class InquiryAdminDeniedException extends PermissionDeniedException {
	public InquiryAdminDeniedException() {
		super("관리자만 문의를 조회하고 답할 수 있어요.");
	}
}
