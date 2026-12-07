package com.pawmento.report.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.report.adapter.in.web.exception.InvalidReportIdException;
import com.pawmento.report.application.port.in.GetReportDetailUseCase;
import com.pawmento.report.application.port.in.ListReportsUseCase;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/admin/reports")
@RequiredArgsConstructor
class AdminReportController {
	private final ListReportsUseCase listReports;
	private final GetReportDetailUseCase getReportDetail;

	@GetMapping
	ReportListResponse list(HttpServletRequest request) {
		var criteria = ReportListQueryParameters.parse(request.getQueryString());
		return ReportListResponse.from(listReports.list(criteria.toQuery()));
	}

	// summary는 더 구체적인 경로라 이 매핑에 걸리지 않는다
	@GetMapping("/{reportId}")
	ReportDetailResponse detail(@LoginMember Long memberId, @PathVariable("reportId") String reportId) {
		return ReportDetailResponse.from(getReportDetail.get(memberId, parseReportId(reportId)));
	}

	// 경로는 문자열로 받아 숫자 형식·범위 오류를 같은 400 문구로 돌려준다
	private static Long parseReportId(String raw) {
		if (!raw.matches("[0-9]{1,19}")) {
			throw new InvalidReportIdException();
		}
		try {
			long id = Long.parseLong(raw);
			if (id <= 0) {
				throw new InvalidReportIdException();
			}
			return id;
		} catch (NumberFormatException e) {
			throw new InvalidReportIdException();
		}
	}

}
