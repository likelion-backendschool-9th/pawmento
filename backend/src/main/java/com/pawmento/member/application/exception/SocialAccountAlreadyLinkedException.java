package com.pawmento.member.application.exception;

import com.pawmento.global.exception.StateConflictException;

// 그 소셜 계정이 다른 회원에 연결돼 있거나, 이 회원에 같은 제공자의 다른 계정이 이미 있다. 409 (#109-S7·S8·S11)
public class SocialAccountAlreadyLinkedException extends StateConflictException {

	public SocialAccountAlreadyLinkedException() {
		super("이미 다른 계정에 연결된 소셜 계정이거나, 같은 종류의 계정이 이미 연결돼 있어요.");
	}
}
