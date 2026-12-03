package com.pawmento.community.application.port.in;

import java.util.List;

// 신고 스냅샷에 담을 글의 값. 작성자 확인과 기각 뒤 재신고 판정을 위해 작성자 id와 버전을 함께 준다
public record PostForReportResult(
		Long postId,
		Long authorId,
		String title,
		String body,
		String categoryCode,
		Long version,
		List<Long> attachmentIds) {

	public PostForReportResult {
		attachmentIds = List.copyOf(attachmentIds);
	}

}
