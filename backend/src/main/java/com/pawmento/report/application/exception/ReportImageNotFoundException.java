package com.pawmento.report.application.exception;

import com.pawmento.global.exception.ResourceNotFoundException;

// 신고가 없거나, 보관본이 정리됐거나, 그 신고가 이 이미지를 가리키지 않는다 (#865-R2)
public final class ReportImageNotFoundException extends ResourceNotFoundException {

	public ReportImageNotFoundException() {
		super("신고 당시 이미지를 찾을 수 없어요.");
	}

}
