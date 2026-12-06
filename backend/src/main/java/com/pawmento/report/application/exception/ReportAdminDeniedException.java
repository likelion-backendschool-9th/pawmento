package com.pawmento.report.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

public final class ReportAdminDeniedException extends PermissionDeniedException {

	public ReportAdminDeniedException() {
		super("관리자만 신고 집계를 조회할 수 있어요.");
	}

}
