package com.pawmento.report.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/reports")
@RequiredArgsConstructor
public class ReportController {

	private final CreateReportUseCase createReportUseCase;

	// 신고 여부와 건수는 신고한 본인 말고는 알리지 않는다. 이 응답도 접수한 신고 id만 돌려준다
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	CreateReportResponse create(@LoginMember Long memberId, @Valid @RequestBody CreateReportRequest request) {
		return new CreateReportResponse(createReportUseCase.create(new CreateReportCommand(memberId,
				request.targetType(), request.targetId(), request.reasonType(), request.reasonDetail())));
	}

}
