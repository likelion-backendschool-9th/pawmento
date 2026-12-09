package com.pawmento.notice.adapter.in.web;

import static com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException.NOTICE_ID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.notice.adapter.in.web.exception.InvalidNoticeRequestException;
import com.pawmento.notice.application.port.in.DeleteNoticeCommand;
import com.pawmento.notice.application.port.in.DeleteNoticeUseCase;
import com.pawmento.notice.application.port.in.EditNoticeCommand;
import com.pawmento.notice.application.port.in.EditNoticeUseCase;
import com.pawmento.notice.application.port.in.GetAdminNoticeUseCase;
import com.pawmento.notice.application.port.in.ListAdminNoticesUseCase;
import com.pawmento.notice.application.port.in.WriteNoticeCommand;
import com.pawmento.notice.application.port.in.WriteNoticeUseCase;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 관리자 공지 목록·한 건 조회·쓰기·고치기·지우기 (#1065-R1~R3). 경로 보호에 더해 유스케이스가 DB 역할을 다시 본다 (#1065-R5)
@RestController
@RequestMapping("/admin/notices")
@RequiredArgsConstructor
class AdminNoticeController {
	private final ListAdminNoticesUseCase list;
	private final GetAdminNoticeUseCase get;
	private final WriteNoticeUseCase write;
	private final EditNoticeUseCase edit;
	private final DeleteNoticeUseCase delete;

	@GetMapping
	NoticeResponse.AdminPage list(@LoginMember Long adminId, HttpServletRequest request) {
		return NoticeResponse.AdminPage.from(list.list(adminId, NoticeQueryParameters.page(request.getQueryString())));
	}

	@GetMapping("/{noticeId}")
	NoticeResponse.Admin get(@LoginMember Long adminId, @PathVariable String noticeId) {
		return NoticeResponse.Admin.from(get.get(adminId, parseId(noticeId)));
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	NoticeResponse.Admin write(@LoginMember Long adminId, @RequestBody NoticeRequest.Write request) {
		return NoticeResponse.Admin.from(write.write(new WriteNoticeCommand(adminId, request.title(), request.body())));
	}

	@PutMapping(path = "/{noticeId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	NoticeResponse.Admin edit(@LoginMember Long adminId, @PathVariable String noticeId,
			@Valid @RequestBody NoticeRequest.Edit request) {
		return NoticeResponse.Admin.from(edit.edit(
				new EditNoticeCommand(adminId, parseId(noticeId), request.title(), request.body(), request.version())));
	}

	@DeleteMapping("/{noticeId}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@LoginMember Long adminId, @PathVariable String noticeId, HttpServletRequest request) {
		Long id = parseId(noticeId);
		delete.delete(new DeleteNoticeCommand(adminId, id, NoticeQueryParameters.version(request.getQueryString())));
	}

	private static Long parseId(String raw) {
		if (raw == null || !raw.matches("[1-9][0-9]{0,18}")) throw new InvalidNoticeRequestException(NOTICE_ID);
		try {
			return Long.parseLong(raw);
		} catch (NumberFormatException overflow) {
			throw new InvalidNoticeRequestException(NOTICE_ID);
		}
	}
}
