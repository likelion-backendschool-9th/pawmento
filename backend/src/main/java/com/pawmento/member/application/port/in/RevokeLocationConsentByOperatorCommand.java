package com.pawmento.member.application.port.in;

import java.util.UUID;

import com.pawmento.member.application.exception.InvalidOperatorRevocationException;

// 운영자가 메일로 받은 위치정보 동의 철회를 처리한다 (#828-S6).
// email: 철회 메일을 보낸 가입 이메일. eraseStoredLocations: 저장된 위치 삭제도 요청했는지.
// requestId: 같은 요청을 다시 보내도 철회 작업이 하나만 생기게 하는 키
public record RevokeLocationConsentByOperatorCommand(Long operatorId, String email, Boolean eraseStoredLocations,
		UUID requestId, Long expectedMemberId, Long expectedRevision) {

	// 운영자는 메일 접수 당시 확인한 회원·동의 세대와 요청 ID를 재시도에도 그대로 쓴다 (#1049-R4).
	public RevokeLocationConsentByOperatorCommand {
		if (email == null || email.isBlank() || requestId == null) {
			throw new InvalidOperatorRevocationException();
		}
		if ((expectedMemberId == null) != (expectedRevision == null)
				|| (expectedRevision != null && (expectedRevision < 0 || expectedMemberId <= 0
						|| Boolean.FALSE.equals(eraseStoredLocations)))) {
			throw InvalidOperatorRevocationException.confirmedTargetRequired();
		}
		if (eraseStoredLocations == null && expectedRevision == null) {
			throw new InvalidOperatorRevocationException();
		}
	}
}
