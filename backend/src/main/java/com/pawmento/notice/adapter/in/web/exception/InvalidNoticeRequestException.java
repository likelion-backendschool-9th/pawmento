package com.pawmento.notice.adapter.in.web.exception;

import com.pawmento.global.exception.RuleViolationException;

public final class InvalidNoticeRequestException extends RuleViolationException {
	public static final String PAGE = "page는 0 이상 107374182 이하의 정수여야 해요.";
	public static final String NOTICE_ID = "noticeId는 양의 정수 공지 ID여야 해요.";
	public static final String VERSION = "version은 0 이상의 정수여야 해요.";
	public static final String CURSOR = "cursor는 공지 목록이 준 값이어야 해요.";

	public InvalidNoticeRequestException(String message) {
		super(message);
	}
}
