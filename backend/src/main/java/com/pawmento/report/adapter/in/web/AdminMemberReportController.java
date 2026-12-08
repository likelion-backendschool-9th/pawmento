package com.pawmento.report.adapter.in.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.report.application.port.in.ListMemberReportsUseCase;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 신고 데이터라 report가 두고, 경로만 관리자 회원 조회와 같은 /admin/members 아래에 둔다 (#748-R2)
@RestController
@RequestMapping("/admin/members")
@RequiredArgsConstructor
class AdminMemberReportController {
	private final ListMemberReportsUseCase listMemberReports;

	// 읽기 전용이지만 회원 식별자가 주소와 nginx 로그에 남지 않게 POST 본문으로 받는다
	@PostMapping(path = "/reports", consumes = MediaType.APPLICATION_JSON_VALUE)
	MemberReportListResponse list(@LoginMember Long adminId, @Valid @RequestBody ListMemberReportsRequest request) {
		return MemberReportListResponse.from(listMemberReports.list(request.toQuery(adminId)));
	}
}
