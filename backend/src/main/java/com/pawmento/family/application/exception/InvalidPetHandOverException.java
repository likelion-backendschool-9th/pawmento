package com.pawmento.family.application.exception;

import com.pawmento.global.exception.RuleViolationException;

// 탈퇴할 때 넘길 반려동물·받을 회원이 맞지 않는다: 내 반려동물이 아니거나, 그 반려동물의 가족이 아니거나, 같은 반려동물을 두 번 골랐다 (#155-S6)
public class InvalidPetHandOverException extends RuleViolationException {

	public InvalidPetHandOverException() {
		super("반려동물을 넘겨받을 가족을 다시 골라 주세요.");
	}
}
