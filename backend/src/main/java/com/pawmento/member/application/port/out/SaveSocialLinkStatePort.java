package com.pawmento.member.application.port.out;

import java.time.Instant;

// 연결 요청 확인값을 저장한다 (#109-R4). 같은 브라우저가 전에 받은 확인값(previousBrowserHash)이 있으면 그 행을 지우고 새로 넣는다.
// 브라우저당 연결은 하나만 진행한다. 그 회원의 만료된 행도 함께 지운다
public interface SaveSocialLinkStatePort {

	void replace(String previousBrowserHash, SocialLinkState state, Instant now);
}
