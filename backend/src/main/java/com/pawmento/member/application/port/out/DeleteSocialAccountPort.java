package com.pawmento.member.application.port.out;

import com.pawmento.member.domain.AuthProvider;

// 회원이 연결한 그 제공자의 소셜 계정을 뗀다. 없으면 아무것도 하지 않는다 (#109-R5)
public interface DeleteSocialAccountPort {

	void delete(Long memberId, AuthProvider provider);
}
