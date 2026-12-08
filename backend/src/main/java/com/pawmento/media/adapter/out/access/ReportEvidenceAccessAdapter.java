package com.pawmento.media.adapter.out.access;

import com.pawmento.media.application.port.out.CheckReportEvidenceAccessPort;
import com.pawmento.report.application.port.in.CanReadReportEvidenceUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ReportEvidenceAccessAdapter implements CheckReportEvidenceAccessPort {
  private final CanReadReportEvidenceUseCase reports;

  @Override
  public boolean canRead(Long memberId, Long reportId, Long assetId) {
    return reports.canRead(memberId, reportId, assetId);
  }
}
