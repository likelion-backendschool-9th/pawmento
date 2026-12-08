package com.pawmento.inquiry.adapter.in.web;

import static com.pawmento.inquiry.adapter.in.web.exception.InvalidInquiryRequestException.INQUIRY_ID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.inquiry.adapter.in.web.exception.InvalidInquiryRequestException;
import com.pawmento.inquiry.application.exception.InquiryClosedException;
import com.pawmento.inquiry.application.exception.InquiryRevocationRequiredException;
import com.pawmento.inquiry.application.port.in.AnswerInquiryCommand;
import com.pawmento.inquiry.application.port.in.AnswerInquiryUseCase;
import com.pawmento.inquiry.application.port.in.GetAdminInquiryQuery;
import com.pawmento.inquiry.application.port.in.GetAdminInquiryUseCase;
import com.pawmento.inquiry.application.port.in.ListAdminInquiriesQuery;
import com.pawmento.inquiry.application.port.in.ListAdminInquiriesUseCase;
import com.pawmento.inquiry.application.port.in.ProcessInquiryRevocationCommand;
import com.pawmento.inquiry.application.port.in.ProcessInquiryRevocationUseCase;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 관리자 문의 목록·상세·답변과 위치 철회 처리 (#956-R3·R4·R6). 경로 보호에 더해 유스케이스가 DB 역할을 다시 본다
@RestController
@RequestMapping("/admin/inquiries")
@RequiredArgsConstructor
class AdminInquiryController {
	private final ListAdminInquiriesUseCase list;
	private final GetAdminInquiryUseCase get;
	private final AnswerInquiryUseCase answer;
	private final ProcessInquiryRevocationUseCase revocation;

	@GetMapping
	AdminInquiryResponse.Page list(@LoginMember Long adminId, HttpServletRequest request) {
		var query = InquiryQueryParameters.admin(request.getQueryString());
		return AdminInquiryResponse.Page.from(list.list(new ListAdminInquiriesQuery(adminId, query.status(), query.page())));
	}

	@GetMapping("/{inquiryId}")
	AdminInquiryResponse get(@LoginMember Long adminId, @PathVariable String inquiryId) {
		return AdminInquiryResponse.from(get.get(new GetAdminInquiryQuery(adminId, parseId(inquiryId))));
	}

	@PutMapping(path = "/{inquiryId}/answer", consumes = MediaType.APPLICATION_JSON_VALUE)
	AdminInquiryResponse answer(@LoginMember Long adminId, @PathVariable String inquiryId,
			@Valid @RequestBody AnswerInquiryRequest request) {
		return AdminInquiryResponse.from(answer.answer(
				new AnswerInquiryCommand(adminId, parseId(inquiryId), request.answer(), request.version())));
	}

	// 본문 없이 부른다. 이미 처리했으면 저장된 결과를 200으로 돌려준다
	@PostMapping("/{inquiryId}/location-revocation")
	InquiryRevocationResponse processRevocation(@LoginMember Long adminId, @PathVariable String inquiryId) {
		return InquiryRevocationResponse.from(
				revocation.process(new ProcessInquiryRevocationCommand(adminId, parseId(inquiryId))));
	}

	// 답변을 막는 두 409는 화면이 구분하도록 코드를 따로 둔다 (#956-R4·R6)
	@ExceptionHandler(InquiryRevocationRequiredException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	AnswerBlocked revocationRequired(InquiryRevocationRequiredException error) {
		return new AnswerBlocked("INQUIRY_REVOCATION_REQUIRED", error.getMessage());
	}

	@ExceptionHandler(InquiryClosedException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	AnswerBlocked closed(InquiryClosedException error) {
		return new AnswerBlocked("INQUIRY_CLOSED", error.getMessage());
	}

	record AnswerBlocked(String code, String message) {
	}

	private static Long parseId(String raw) {
		if (raw == null || !raw.matches("[1-9][0-9]{0,18}")) throw new InvalidInquiryRequestException(INQUIRY_ID);
		try {
			return Long.parseLong(raw);
		} catch (NumberFormatException overflow) {
			throw new InvalidInquiryRequestException(INQUIRY_ID);
		}
	}
}
