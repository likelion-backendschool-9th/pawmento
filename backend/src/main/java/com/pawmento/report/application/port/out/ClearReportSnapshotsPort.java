package com.pawmento.report.application.port.out;

import java.time.Instant;

// 대상 작성자로 신고 보관본을 비운다. 이미 비운 신고는 건드리지 않는다 (#155-S35)
public interface ClearReportSnapshotsPort {

	void clearOfAuthor(Long targetAuthorId, Instant clearedAt);

}
