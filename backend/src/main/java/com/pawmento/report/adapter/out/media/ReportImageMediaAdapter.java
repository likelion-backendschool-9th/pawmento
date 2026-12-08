package com.pawmento.report.adapter.out.media;

import org.springframework.stereotype.Component;

import com.pawmento.media.application.port.in.GetReportEvidenceMediaQuery;
import com.pawmento.media.application.port.in.GetReportEvidenceMediaUseCase;
import com.pawmento.report.application.port.in.GetReportImageUseCase.File;
import com.pawmento.report.application.port.out.ReadReportImagePort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class ReportImageMediaAdapter implements ReadReportImagePort {

	private final GetReportEvidenceMediaUseCase media;

	@Override
	public File read(Long memberId, Long reportId, Long assetId, boolean thumbnail) {
		var file = media.get(new GetReportEvidenceMediaQuery(memberId, reportId, assetId, thumbnail));
		return new File(file.filename(), file.mimeType(), file.sizeBytes(), file.content());
	}

}
