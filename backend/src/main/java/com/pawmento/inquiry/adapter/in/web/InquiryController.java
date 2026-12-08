package com.pawmento.inquiry.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.inquiry.application.port.in.ListMyInquiriesQuery;
import com.pawmento.inquiry.application.port.in.ListMyInquiriesUseCase;
import com.pawmento.inquiry.application.port.in.SubmitInquiryCommand;
import com.pawmento.inquiry.application.port.in.SubmitInquiryUseCase;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

// 회원의 문의 보내기와 내 문의 내역 (#956-R1·R2). 로그인 회원만 쓴다
@RestController
@RequestMapping("/inquiries")
@RequiredArgsConstructor
class InquiryController {
	private final SubmitInquiryUseCase submit;
	private final ListMyInquiriesUseCase mine;

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	MyInquiryResponse submit(@LoginMember Long memberId, @RequestBody SubmitInquiryRequest request) {
		return MyInquiryResponse.from(submit.submit(
				new SubmitInquiryCommand(memberId, request.category(), request.title(), request.content(),
						request.eraseStoredLocations())));
	}

	@GetMapping("/me")
	MyInquiryResponse.Page mine(@LoginMember Long memberId, HttpServletRequest request) {
		return MyInquiryResponse.Page.from(
				mine.list(new ListMyInquiriesQuery(memberId, InquiryQueryParameters.myPage(request.getQueryString()))));
	}
}
