package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.SocialAccount;

// 로그인한 회원에 소셜 계정을 붙인다 (#109-R4). 같은 계정이 이미 이 회원에 있으면 그대로 둔다.
// 다른 회원에 있거나 이 회원에 같은 제공자의 다른 계정이 있으면 SocialAccountAlreadyLinkedException
public interface LinkSocialAccountPort {

	void link(SocialAccount account);
}
