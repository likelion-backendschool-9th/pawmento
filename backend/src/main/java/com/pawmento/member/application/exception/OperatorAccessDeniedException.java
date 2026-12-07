package com.pawmento.member.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

// 운영자 철회는 지금 관리자 역할인 회원만 한다. 쿠키의 역할이 아니라 DB의 현재 역할로 본다. 403 (#828)
public class OperatorAccessDeniedException extends PermissionDeniedException {

	public OperatorAccessDeniedException() {
		super("관리자만 위치정보 동의 철회를 처리할 수 있어요.");
	}
}
