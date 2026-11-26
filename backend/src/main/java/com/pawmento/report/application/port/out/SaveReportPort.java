package com.pawmento.report.application.port.out;

import java.time.Instant;

import com.pawmento.report.domain.Report;

public interface SaveReportPort {

	// 처리 대기(PENDING) 신고로 저장하고 id를 돌려준다. capturedAt(스냅샷을 읽은 시각)을 접수 시각 created_at으로 남긴다.
	// 같은 회원의 같은 대상 PENDING 신고가 이미 있으면 DuplicateReportException이다
	Long save(Report report, Instant capturedAt);

}
