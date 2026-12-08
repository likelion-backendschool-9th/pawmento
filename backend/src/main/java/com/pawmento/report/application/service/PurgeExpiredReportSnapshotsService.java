package com.pawmento.report.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.port.in.PurgeExpiredReportSnapshotsUseCase;
import com.pawmento.report.application.port.out.ClearReportSnapshotsPort;

import lombok.RequiredArgsConstructor;

// 약관 제10조 ②와 개인정보 수집·이용 동의 2항의 "처리 후 1년 뒤 파기"를 지킨다 (#649).
// 처리 시각에서 한국 날짜 기준으로 1년이 지난 RESOLVED·DISMISSED 신고만 대상이고, PENDING은 처리 전이라 남긴다
@Service
@RequiredArgsConstructor
public class PurgeExpiredReportSnapshotsService implements PurgeExpiredReportSnapshotsUseCase {

	static final int RETENTION_YEARS = 1;

	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private final ClearReportSnapshotsPort clearReportSnapshotsPort;

	private final Clock clock;

	@Override
	@Transactional
	public int purgeExpired() {
		Instant now = Instant.now(clock);
		Instant cutoff = now.atZone(SEOUL).minusYears(RETENTION_YEARS).toInstant();
		return clearReportSnapshotsPort.clearDecidedBefore(cutoff, now);
	}

}
