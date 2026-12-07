package com.pawmento.member.application.port.in;

import java.util.UUID;

import com.pawmento.member.application.exception.InvalidOperatorRevocationException;

// 운영자가 메일로 받은 위치정보 동의 철회를 처리한다 (#828-S6).
// email: 철회 메일을 보낸 가입 이메일. eraseStoredLocations: 저장된 위치 삭제도 요청했는지.
// requestId: 같은 요청을 다시 보내도 철회 작업이 하나만 생기게 하는 키
public record RevokeLocationConsentByOperatorCommand(Long operatorId, String email, Boolean eraseStoredLocations,
		UUID requestId) {

	// eraseStoredLocations가 없으면 삭제 요청이 동의만 철회로 처리될 수 있어 거절한다 (#853 리뷰).
	// requestId는 동의만 철회할 때는 쓰지 않지만 두 경로 모두 받는다. 운영자가 메일 한 통마다 요청 id를 처리 기록에 적어,
	// 어느 경로로 처리했든 처리 기록과 서버 로그를 같은 id로 맞춰 보게 한다 (location-withdrawal-by-mail.md 처리 절차 4)
	public RevokeLocationConsentByOperatorCommand {
		if (email == null || email.isBlank() || eraseStoredLocations == null || requestId == null) {
			throw new InvalidOperatorRevocationException();
		}
	}
}
