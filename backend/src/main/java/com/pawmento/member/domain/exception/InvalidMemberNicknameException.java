package com.pawmento.member.domain.exception;

import com.pawmento.global.exception.RuleViolationException;

// 닉네임 규칙 위반. 400 VALIDATION으로 나간다 (#52, #450)
public class InvalidMemberNicknameException extends RuleViolationException {

	public InvalidMemberNicknameException() {
		this("닉네임은 1~20자로 입력해 주세요.");
	}

	// 길이 말고 다른 규칙(#, 보이지 않는 문자, 운영자 사칭 단어)에 걸리면 이유에 맞는 문구를 넘긴다 (#450)
	public InvalidMemberNicknameException(String message) {
		super(message);
	}
}
