package com.pawmento.member.application.service;

import com.pawmento.member.application.exception.DuplicateEmailException;
import com.pawmento.member.application.exception.WithdrawnEmailConflictException;
import com.pawmento.member.application.port.out.ExistsMemberPort;

// 이미 있는 이메일로 가입하려 할 때 낼 409를 고른다. 탈퇴 대기면 복구 안내, 아니면 이미 가입된 이메일 (#155-S13)
final class EmailConflicts {

	private EmailConflicts() {
	}

	static RuntimeException of(ExistsMemberPort existsMemberPort, String normalizedEmail) {
		if (existsMemberPort.existsWithdrawnByEmail(normalizedEmail)) {
			return new WithdrawnEmailConflictException();
		}
		return new DuplicateEmailException();
	}
}
