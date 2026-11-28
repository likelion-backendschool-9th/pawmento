package com.pawmento.report.application.port.in;

public record ListReportsQuery(ReportStatus status, int size, Long beforeReportId) {
}
