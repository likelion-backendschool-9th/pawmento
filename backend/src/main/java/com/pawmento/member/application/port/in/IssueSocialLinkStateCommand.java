package com.pawmento.member.application.port.in;

// provider: "kakao" 같은 경로 값. previousBrowserToken: 요청에 이미 있던 SOCIAL_LINK 쿠키 값(없으면 null)
public record IssueSocialLinkStateCommand(Long memberId, String provider, String previousBrowserToken) {
}
