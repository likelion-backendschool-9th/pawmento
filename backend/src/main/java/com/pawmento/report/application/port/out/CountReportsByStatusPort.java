package com.pawmento.report.application.port.out;

import java.util.Map;

public interface CountReportsByStatusPort {

	Map<String, Long> countByStatus();

}
