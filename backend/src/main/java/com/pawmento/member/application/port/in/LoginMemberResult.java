package com.pawmento.member.application.port.in;

import java.time.Duration;

// 쿠키·HTTP를 모르는 로그인 결과다.
// 탈퇴 대기 회원이 본인 확인을 마치면 로그인 대신 복구 안내를 돌려준다. 이때 accessToken·member는 비어 있다 (#155-R3)
public record LoginMemberResult(String accessToken, MemberResult member, RestoreRequired restore) {

	// 복구 토큰 원문(쿠키로만 보냄), 화면에 주는 공개 키, 쿠키를 둘 시간(10분과 보관 마감 중 이른 쪽까지)
	public record RestoreRequired(String restoreToken, String restoreKey, Duration validFor) {
	}

	public static LoginMemberResult loggedIn(String accessToken, MemberResult member) {
		return new LoginMemberResult(accessToken, member, null);
	}

	public static LoginMemberResult restoreRequired(String restoreToken, String restoreKey, Duration validFor) {
		return new LoginMemberResult(null, null, new RestoreRequired(restoreToken, restoreKey, validFor));
	}

	public boolean needsRestore() {
		return restore != null;
	}
}