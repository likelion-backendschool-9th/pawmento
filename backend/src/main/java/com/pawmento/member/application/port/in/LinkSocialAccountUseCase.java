package com.pawmento.member.application.port.in;

// 연결 요청을 확인하고 제공자 인증을 거친 소셜 계정을 붙인다. 붙인 뒤의 로그인 방법 목록을 돌려준다 (#109-R4)
public interface LinkSocialAccountUseCase {

	SocialAccountsResult link(LinkSocialAccountCommand command);
}
