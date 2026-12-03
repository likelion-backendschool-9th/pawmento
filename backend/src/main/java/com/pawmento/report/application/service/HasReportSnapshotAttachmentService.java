package com.pawmento.report.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.port.in.HasReportSnapshotAttachmentUseCase;
import com.pawmento.report.application.port.out.LoadReportSnapshotAttachmentPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class HasReportSnapshotAttachmentService implements HasReportSnapshotAttachmentUseCase {

	private final LoadReportSnapshotAttachmentPort attachments;

	@Override
	@Transactional(readOnly = true)
	public boolean exists(Long assetId) {
		return attachments.existsByAssetId(assetId);
	}
}
