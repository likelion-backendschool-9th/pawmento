package com.pawmento.member.application.port.out;

public interface DeleteRestoreTokenPort {
	// 토큰을 지워 한 번만 쓰이게 한다. 먼저 지운 요청만 true다 (#155-S12)
	boolean spend(Long tokenId);

	// 복구하면 그 회원의 남은 복구 토큰을 모두 지운다
	void deleteAllOf(Long memberId);
}
