package com.pawmento.report.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.report.application.port.in.GetReportSummaryUseCase;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/admin/reports/summary")
@RequiredArgsConstructor
class AdminReportSummaryController {

	private final GetReportSummaryUseCase reportSummary;

	@GetMapping
	GetReportSummaryUseCase.Summary get(@LoginMember Long memberId) {
		return reportSummary.get(memberId);
	}

}
