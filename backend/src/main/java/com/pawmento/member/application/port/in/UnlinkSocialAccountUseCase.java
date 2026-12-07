package com.pawmento.member.application.port.in;

// 연결한 소셜 계정을 뗀다. 로그인 방법이 하나 이상 남을 때만 뗀다 (#109-R5)
public interface UnlinkSocialAccountUseCase {

	void unlink(UnlinkSocialAccountCommand command);
}
