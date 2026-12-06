package com.pawmento.report.application.port.out;

public interface CheckReportAdminAccessPort {

	void requireAdmin(Long memberId);

}
