package com.pawmento.member.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

// 연결 요청을 확인할 수 없다. state·브라우저·회원·제공자·만료 중 하나라도 맞지 않거나 이미 쓴 요청이다. 403 (#109-S17)
public class InvalidSocialLinkStateException extends PermissionDeniedException {

	public InvalidSocialLinkStateException() {
		super("연결 요청을 확인할 수 없어요. 처음부터 다시 연결해 주세요.");
	}
}
