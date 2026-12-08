package com.pawmento.report.application.port.in;

import java.io.InputStream;
import java.util.function.Supplier;

// 관리자가 신고 당시 글 이미지를 읽는다 (#865-R2). 관리자가 아니면 403, 신고나 신고·이미지 관계가 없으면 404다
public interface GetReportImageUseCase {

	File get(Long memberId, Long reportId, Long assetId, boolean thumbnail);

	record File(String filename, String mimeType, long sizeBytes, Supplier<InputStream> content) {
	}

}
