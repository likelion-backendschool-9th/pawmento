package com.pawmento.member.application.port.in;

// 로그인한 회원이 소셜 계정 연결을 시작한다 (#109-R4)
public interface IssueSocialLinkStateUseCase {

	SocialLinkStateResult issue(IssueSocialLinkStateCommand command);
}
