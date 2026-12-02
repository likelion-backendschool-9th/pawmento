package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.AuthProvider;

// 하드 삭제한 소셜 계정과 제공자(카카오·구글)의 연결을 끊는다 (#155-S14)
public interface UnlinkSocialAccountPort {

	// refreshToken은 구글만 쓴다(복호화한 원문). 카카오는 어드민 키로 끊어서 null을 넘긴다
	UnlinkResult unlink(AuthProvider provider, String providerUserId, String refreshToken);

	enum UnlinkResult {
		// 끊었거나 이미 끊겨 있다 → 목록에서 지운다
		UNLINKED,
		// 키나 토큰이 없어 끊을 수 없다. 다시 해도 결과가 같다 → 목록에서 지운다
		SKIPPED,
		// 네트워크 문제나 제공자 장애. 다음에 다시 해 볼 만하다 → 실패 횟수를 1 올린다
		FAILED
	}
}
