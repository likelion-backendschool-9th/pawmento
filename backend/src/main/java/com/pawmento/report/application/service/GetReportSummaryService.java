package com.pawmento.report.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.port.in.GetReportSummaryUseCase;
import com.pawmento.report.application.port.in.ReportStatus;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;
import com.pawmento.report.application.port.out.CountReportsByStatusPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class GetReportSummaryService implements GetReportSummaryUseCase {

	private final CheckReportAdminAccessPort access;
	private final CountReportsByStatusPort reports;

	@Override
	@Transactional(readOnly = true)
	public Summary get(Long memberId) {
		access.requireAdmin(memberId);
		var counts = reports.countByStatus();
		long pending = counts.getOrDefault(ReportStatus.PENDING.name(), 0L);
		long resolved = counts.getOrDefault(ReportStatus.RESOLVED.name(), 0L);
		long dismissed = counts.getOrDefault(ReportStatus.DISMISSED.name(), 0L);
		long total = counts.values().stream().mapToLong(Long::longValue).sum();

		return new Summary(pending, resolved, dismissed, total - pending - resolved - dismissed, total);
	}

}
