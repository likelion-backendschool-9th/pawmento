package com.pawmento.report.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.port.in.ClearReportSnapshotsUseCase;
import com.pawmento.report.application.port.out.ClearReportSnapshotsPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ClearReportSnapshotsService implements ClearReportSnapshotsUseCase {

	private final ClearReportSnapshotsPort clearReportSnapshotsPort;

	private final Clock clock;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void clearOfAuthor(Long memberId) {
		clearReportSnapshotsPort.clearOfAuthor(memberId, Instant.now(clock));
	}

}
