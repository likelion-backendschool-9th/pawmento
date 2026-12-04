package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.DeleteExpiredLocationUsageRecordsUseCase;
import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.domain.LocationUsage;

import lombok.RequiredArgsConstructor;

// 기록한 날부터 6개월이 지난 확인자료를 지운다 (#510-R4)
@Service
@RequiredArgsConstructor
public class DeleteExpiredLocationUsageRecordsService implements DeleteExpiredLocationUsageRecordsUseCase {

	private final DeleteLocationUsagePort deleteLocationUsagePort;

	private final Clock clock;

	@Override
	@Transactional
	public int deleteExpired() {
		Instant cutoff = Instant.now(clock)
			.atZone(LocationUsages.SEOUL)
			.minusMonths(LocationUsage.RETENTION_MONTHS)
			.toInstant();
		return deleteLocationUsagePort.deleteUsedBefore(cutoff);
	}
}
