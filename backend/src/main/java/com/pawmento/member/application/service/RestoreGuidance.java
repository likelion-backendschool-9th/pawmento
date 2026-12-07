package com.pawmento.member.application.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.in.LoginMemberResult;
import com.pawmento.member.application.port.out.SaveRestoreTokenPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 이메일·소셜 로그인이 함께 쓰는 복구 안내 (#155-R3)
@Component
@RequiredArgsConstructor
public class RestoreGuidance {

	static final Duration TOKEN_TTL = Duration.ofMinutes(10);

	private final RestoreTokens restoreTokens;

	private final SaveRestoreTokenPort saveRestoreTokenPort;

	// 본인 확인을 마친 탈퇴 대기 회원에게 복구 토큰을 발급한다.
	// 마감이 지났으면 비어 있고, 부른 쪽이 없는 계정처럼 로그인 실패로 다룬다 (#155-S8, #155-S22)
	public Optional<LoginMemberResult> offer(Member member, Instant now) {
		if (!member.isRestorableAt(now)) {
			return Optional.empty();
		}
		Instant expiresAt = earlier(now.plus(TOKEN_TTL), member.restoreDeadline());
		String token = restoreTokens.newToken();
		saveRestoreTokenPort.save(member.getId(), restoreTokens.hash(token), member.getAuthVersion(), expiresAt, now);
		return Optional.of(LoginMemberResult.restoreRequired(token, restoreTokens.key(token), Duration.between(now, expiresAt),
				member.getWithdrawnAt(), member.restoreDeadline()));
	}

	private static Instant earlier(Instant a, Instant b) {
		return a.isBefore(b) ? a : b;
	}
}
