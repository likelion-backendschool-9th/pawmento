package com.pawmento.member.application.port.in;

// 로그인한 회원의 로그인 방법 목록 (#109-R3)
public interface ListSocialAccountsUseCase {

	SocialAccountsResult list(Long memberId);
}
