package com.pawmento.report.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

// 처리자가 그 신고의 신고자이거나 대상 작성자다 (#92 Q3·Q5). 신고 상태와 상관없이 먼저 본다
public final class ReportOwnDecisionDeniedException extends PermissionDeniedException {

	public ReportOwnDecisionDeniedException() {
		super("본인이 신고했거나 본인 글에 대한 신고는 처리할 수 없어요.");
	}

}
