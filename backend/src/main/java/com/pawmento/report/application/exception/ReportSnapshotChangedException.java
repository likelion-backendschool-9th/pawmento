package com.pawmento.report.application.exception;

import com.pawmento.global.exception.StateConflictException;

public class ReportSnapshotChangedException extends StateConflictException {

	public ReportSnapshotChangedException() {
		super("게시글 이미지가 변경됐어요. 다시 신고해 주세요.");
	}

}
