package com.pawmento.member.application.exception;

import com.pawmento.global.exception.RuleViolationException;

// 운영자 철회 요청에 회원 이메일이나 요청 id가 없다. 400 (#828)
public class InvalidOperatorRevocationException extends RuleViolationException {

	public InvalidOperatorRevocationException() {
		super("회원 이메일과 요청 id를 함께 보내 주세요.");
	}
}
