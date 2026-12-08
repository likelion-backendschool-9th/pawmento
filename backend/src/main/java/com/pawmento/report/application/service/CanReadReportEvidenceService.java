package com.pawmento.report.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.exception.ReportAdminDeniedException;
import com.pawmento.report.application.port.in.CanReadReportEvidenceUseCase;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;
import com.pawmento.report.application.port.out.LoadReportSnapshotAttachmentPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class CanReadReportEvidenceService implements CanReadReportEvidenceUseCase {

	private final CheckReportAdminAccessPort access;
	private final LoadReportSnapshotAttachmentPort attachments;

	@Override
	@Transactional(readOnly = true)
	public boolean canRead(Long memberId, Long reportId, Long assetId) {
		if (reportId == null || reportId <= 0 || assetId == null || assetId <= 0) {
			return false;
		}
		try {
			access.requireAdmin(memberId);
		}
		catch (ReportAdminDeniedException denied) {
			return false;
		}
		return attachments.existsInSnapshot(reportId, assetId);
	}

}
