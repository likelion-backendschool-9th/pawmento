package com.pawmento.member.application.port.out;

import java.util.List;

import com.pawmento.member.domain.SocialAccount;

// 회원이 연결한 소셜 로그인 방법을 연결한 순서로 읽는다 (#109-R3)
public interface LoadSocialAccountsPort {

	List<SocialAccount> loadByMember(Long memberId);
}
