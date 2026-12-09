package com.pawmento.member.application.exception;

import com.pawmento.global.exception.RuleViolationException;

// 운영자 철회 요청에 회원 이메일이나 요청 id가 없다. 400 (#828)
public class InvalidOperatorRevocationException extends RuleViolationException {

	public InvalidOperatorRevocationException() {
		this("회원 이메일, 철회 범위, 요청 ID를 확인해 주세요.");
	}
	private InvalidOperatorRevocationException(String message) {
		super(message);
	}

	public static InvalidOperatorRevocationException confirmedTargetRequired() {
		return new InvalidOperatorRevocationException("전체 철회 의사와 가입 이메일을 확인한 뒤 회원과 동의 세대를 기록해 주세요.");
	}
}
