package com.pawmento.member.application.port.in;

// 하드 삭제한 소셜 계정의 제공자 연결을 끊는다. 끊긴 계정 수를 돌려준다 (#155-S14, #155-S16, #155-S17)
public interface UnlinkSocialAccountsUseCase {
	int unlinkPending();
}
