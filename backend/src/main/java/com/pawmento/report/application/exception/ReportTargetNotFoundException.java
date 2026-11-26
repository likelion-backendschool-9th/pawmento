package com.pawmento.report.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

// 없는 대상이거나 접수할 때 이미 지운 대상. 공개 상세와 같이 404다
public class ReportTargetNotFoundException extends ResourceNotFoundException {
	public ReportTargetNotFoundException() {
		super("신고할 글을 찾을 수 없어요.");
	}
}
