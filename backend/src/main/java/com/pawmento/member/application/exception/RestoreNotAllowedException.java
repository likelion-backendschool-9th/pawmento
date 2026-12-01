package com.pawmento.member.application.exception;

import com.pawmento.global.exception.PermissionDeniedException;

// 복구 쿠키가 없거나, 만료·이미 사용·다른 탈퇴의 토큰이거나, 마감이 지났다 (#155-S12, #155-S18).
// 어느 경우인지 구분해 알려 주지 않는다
public class RestoreNotAllowedException extends PermissionDeniedException {

	public RestoreNotAllowedException() {
		super("복구할 수 없어요. 다시 로그인해 주세요.");
	}
}
