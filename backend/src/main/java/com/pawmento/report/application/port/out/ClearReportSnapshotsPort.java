package com.pawmento.report.application.port.out;

import java.time.Instant;

// 대상 작성자로 신고 보관본과 이미지 참조를 비운다. 이미 비운 신고 행은 다시 갱신하지 않는다 (#155-S35)
public interface ClearReportSnapshotsPort {

	void clearOfAuthor(Long targetAuthorId, Instant clearedAt);

}
