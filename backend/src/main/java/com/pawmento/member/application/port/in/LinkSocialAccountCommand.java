package com.pawmento.member.application.port.in;

// browserToken: 요청의 SOCIAL_LINK 쿠키 값(없으면 null). code는 로그에 남기지 않는다
public record LinkSocialAccountCommand(Long memberId, String provider, String code, String state,
		String redirectUri, String browserToken) {

	@Override
	public String toString() {
		return "LinkSocialAccountCommand[memberId=" + memberId + ", provider=" + provider + ", code=****]";
	}
}
