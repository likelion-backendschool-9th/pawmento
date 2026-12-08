package com.pawmento.report.application.port.out;

import java.time.Instant;

// 신고 보관본과 이미지 참조를 비운다. 이미 비운 신고 행은 다시 갱신하지 않는다 (#155-S35, #649)
public interface ClearReportSnapshotsPort {

	// 대상 작성자로 비운다. 처리 대기 신고도 비운다 (#155-S35)
	void clearOfAuthor(Long targetAuthorId, Instant clearedAt);

	// 처리 시각이 cutoff 이전인 RESOLVED·DISMISSED 신고의 보관본·이미지 참조와 상세 사유를 비우고, 바꾼 신고 수를 돌려준다 (#649).
	// 처리 시각이 없는 예전 처리 행은 접수 시각으로 본다
	int clearDecidedBefore(Instant cutoff, Instant clearedAt);

}
