package com.pawmento.member.application.port.in;

import java.time.Duration;
import java.time.Instant;

// 쿠키·HTTP를 모르는 로그인 결과다.
// 탈퇴 대기 회원이 본인 확인을 마치면 로그인 대신 복구 안내를 돌려준다. 이때 accessToken·member는 비어 있다 (#155-R3)
public record LoginMemberResult(String accessToken, MemberResult member, RestoreRequired restore) {

	// 복구 토큰 원문(쿠키로만 보냄), 화면에 주는 공개 키, 쿠키를 둘 시간(10분과 보관 마감 중 이른 쪽까지)
	// 탈퇴 시각과 복구 마감(탈퇴 + 30일)은 복구 창이 날짜로 보여 준다 (#904)
	public record RestoreRequired(String restoreToken, String restoreKey, Duration validFor, Instant withdrawnAt,
			Instant restoreDeadline) {
	}

	public static LoginMemberResult loggedIn(String accessToken, MemberResult member) {
		return new LoginMemberResult(accessToken, member, null);
	}

	public static LoginMemberResult restoreRequired(String restoreToken, String restoreKey, Duration validFor,
			Instant withdrawnAt, Instant restoreDeadline) {
		return new LoginMemberResult(null, null,
				new RestoreRequired(restoreToken, restoreKey, validFor, withdrawnAt, restoreDeadline));
	}

	public boolean needsRestore() {
		return restore != null;
	}
}
