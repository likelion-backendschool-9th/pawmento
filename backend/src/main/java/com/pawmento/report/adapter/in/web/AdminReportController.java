package com.pawmento.report.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.report.application.port.in.ListReportsUseCase;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/admin/reports")
@RequiredArgsConstructor
class AdminReportController {
	private final ListReportsUseCase listReports;

	@GetMapping
	ReportListResponse list(HttpServletRequest request) {
		var criteria = ReportListQueryParameters.parse(request.getQueryString());
		return ReportListResponse.from(listReports.list(criteria.toQuery()));
	}

}
