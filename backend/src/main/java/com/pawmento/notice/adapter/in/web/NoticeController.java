package com.pawmento.notice.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.notice.application.port.in.ListNoticesUseCase;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

// 회원 공지 목록 (#1065-R4). 로그인한 회원만 본다. 회원 ID는 쓰지 않지만 로그인 여부를 받는 자리로 둔다
@RestController
@RequestMapping("/notices")
@RequiredArgsConstructor
class NoticeController {
	private final ListNoticesUseCase list;

	@GetMapping
	NoticeResponse.MemberSlice list(@LoginMember Long memberId, HttpServletRequest request) {
		return NoticeResponse.MemberSlice.from(list.list(NoticeQueryParameters.cursor(request.getQueryString())));
	}
}
